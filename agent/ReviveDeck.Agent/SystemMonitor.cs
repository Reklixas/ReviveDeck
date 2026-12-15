using System.Diagnostics;
using System.Globalization;
using System.Net.NetworkInformation;
using System.Runtime.InteropServices;

namespace ReviveDeck;

public sealed record GpuStat(string Name, double Load, double? Temp, double? MemUsed, double? MemTotal);
public sealed record RamInfo(double Used, double Total);
public sealed record NetInfo(double Down, double Up);
public sealed record DriveStat(string Name, double Used, double Total);
public sealed record SysSnapshot(double Cpu, RamInfo Ram, GpuStat? Gpu, NetInfo Net, List<DriveStat> Disks, long Uptime);

/// <summary>
/// CPU, RAM, GPU and network once a second. Uses the same Windows performance counters as Task Manager
/// (so the numbers match what the user sees there), plus nvidia-smi for temperature and VRAM size when present.
/// </summary>
public sealed class HardwareWatch
{
    public event Action<SysSnapshot>? Updated;
    public SysSnapshot? Last { get; private set; }

    private System.Threading.Timer? _timer;
    private readonly object _tickGate = new();
    private Pdh.Query? _pdh;
    private Pdh.Counter? _cpu, _gpuEngine, _gpuMem;
    private long _lastRx, _lastTx, _lastNetTicks;
    private ulong _lastIdle, _lastKernel, _lastUser;
    private NvidiaSmi? _nvidia;
    private List<DriveStat> _disks = [];
    private DateTime _disksAt;

    /// <summary>Fixed drives, in GB (read every 10 s; disks change slowly).</summary>
    private static List<DriveStat> ReadDisks()
    {
        var list = new List<DriveStat>();
        try
        {
            foreach (var d in DriveInfo.GetDrives())
            {
                if (d.DriveType != DriveType.Fixed || !d.IsReady) continue;
                const double Gb = 1024.0 * 1024 * 1024;
                list.Add(new DriveStat(d.Name.TrimEnd('\\'), Math.Round((d.TotalSize - d.TotalFreeSpace) / Gb), Math.Round(d.TotalSize / Gb)));
            }
        }
        catch { }
        return list;
    }

    public void Start()
    {
        try
        {
            _pdh = new Pdh.Query();
            _cpu = _pdh.TryAdd(@"\Processor Information(_Total)\% Processor Utility");
            _gpuEngine = _pdh.TryAdd(@"\GPU Engine(*engtype_3D)\Utilization Percentage");
            _gpuMem = _pdh.TryAdd(@"\GPU Adapter Memory(*)\Dedicated Usage");
            _pdh.Collect();
        }
        catch (Exception ex) { Log.Error("performance counters unavailable", ex); _pdh = null; }

        _nvidia = NvidiaSmi.TryCreate();
        _nvidia?.Start();
        _timer = new System.Threading.Timer(_ => Tick(), null, 1000, 1000);
    }

    public void Stop()
    {
        _timer?.Dispose();
        _nvidia?.Stop();
        _pdh?.Dispose();
    }

    private void Tick()
    {
        if (!Monitor.TryEnter(_tickGate)) return; // never pile up if a tick is slow
        try
        {
            double? pdhCpu = null, gpuLoad = null, gpuMem = null;
            if (_pdh is not null)
            {
                _pdh.Collect();
                if (_cpu is not null && _cpu.TryRead(out var c)) pdhCpu = Math.Min(100, c);
                if (_gpuEngine is not null) gpuLoad = MaxPerAdapter(_gpuEngine.ReadAll());
                if (_gpuMem is not null)
                {
                    var mem = _gpuMem.ReadAll();
                    if (mem.Count > 0) gpuMem = mem.Values.Max() / 1024 / 1024 / 1024;
                }
            }

            var cpu = pdhCpu ?? CpuFromSystemTimes();
            var ram = ReadRam();
            var nv = _nvidia?.Last;
            GpuStat? gpu = null;
            if (nv is not null)
                gpu = new GpuStat(nv.Name, Math.Round(gpuLoad ?? nv.Load), nv.Temp, Round1(gpuMem ?? nv.MemUsed), Round1(nv.MemTotal));
            else if (gpuLoad is not null)
                gpu = new GpuStat("GPU", Math.Round(gpuLoad.Value), null, Round1(gpuMem), null);

            if ((DateTime.UtcNow - _disksAt).TotalSeconds >= 10) { _disks = ReadDisks(); _disksAt = DateTime.UtcNow; }
            var snap = new SysSnapshot(Math.Round(cpu), ram, gpu, ReadNet(), _disks, Environment.TickCount64 / 1000);
            Last = snap;
            Updated?.Invoke(snap);
        }
        catch (Exception ex) { Log.Error("system tick", ex); }
        finally { Monitor.Exit(_tickGate); }
    }

    private static double? Round1(double? v) => v is null ? null : Math.Round(v.Value, 1);

    /// <summary>GPU engine instances are named "pid_..._luid_0x..._0x..._phys_0_eng_0_engtype_3D"; sum per adapter, take the busiest.</summary>
    private static double? MaxPerAdapter(Dictionary<string, double> engines)
    {
        if (engines.Count == 0) return null;
        var perAdapter = new Dictionary<string, double>();
        foreach (var (name, value) in engines)
        {
            var i = name.IndexOf("luid_", StringComparison.Ordinal);
            var j = i < 0 ? -1 : name.IndexOf("_phys", i, StringComparison.Ordinal);
            var key = i >= 0 && j > i ? name[i..j] : "gpu";
            perAdapter[key] = perAdapter.GetValueOrDefault(key) + value;
        }
        return Math.Min(100, perAdapter.Values.Max());
    }

    private double CpuFromSystemTimes()
    {
        if (!GetSystemTimes(out var idle, out var kernel, out var user)) return 0;
        ulong I(FILETIME f) => ((ulong)f.High << 32) | f.Low;
        ulong di = I(idle) - _lastIdle, dk = I(kernel) - _lastKernel, du = I(user) - _lastUser;
        _lastIdle = I(idle); _lastKernel = I(kernel); _lastUser = I(user);
        var total = dk + du; // kernel time includes idle time
        return total == 0 ? 0 : Math.Clamp(100.0 * (total - di) / total, 0, 100);
    }

    private static RamInfo ReadRam()
    {
        var m = new MEMORYSTATUSEX { Length = (uint)Marshal.SizeOf<MEMORYSTATUSEX>() };
        if (!GlobalMemoryStatusEx(ref m)) return new RamInfo(0, 0);
        const double Gb = 1024.0 * 1024 * 1024;
        return new RamInfo(Math.Round((m.TotalPhys - m.AvailPhys) / Gb, 1), Math.Round(m.TotalPhys / Gb, 1));
    }

    private NetInfo ReadNet()
    {
        long rx = 0, tx = 0;
        try
        {
            foreach (var nic in NetworkInterface.GetAllNetworkInterfaces())
            {
                if (nic.OperationalStatus != OperationalStatus.Up) continue;
                if (nic.NetworkInterfaceType is NetworkInterfaceType.Loopback or NetworkInterfaceType.Tunnel) continue;
                var s = nic.GetIPStatistics();
                rx += s.BytesReceived;
                tx += s.BytesSent;
            }
        }
        catch { return new NetInfo(0, 0); }

        var now = Stopwatch.GetTimestamp();
        NetInfo result = new(0, 0);
        if (_lastNetTicks != 0)
        {
            var seconds = (now - _lastNetTicks) / (double)Stopwatch.Frequency;
            if (seconds > 0)
                result = new NetInfo(Math.Max(0, Math.Round((rx - _lastRx) / seconds)), Math.Max(0, Math.Round((tx - _lastTx) / seconds)));
        }
        _lastRx = rx; _lastTx = tx; _lastNetTicks = now;
        return result;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct FILETIME { public uint Low; public uint High; }

    [StructLayout(LayoutKind.Sequential)]
    private struct MEMORYSTATUSEX
    {
        public uint Length, MemoryLoad;
        public ulong TotalPhys, AvailPhys, TotalPageFile, AvailPageFile, TotalVirtual, AvailVirtual, AvailExtendedVirtual;
    }

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool GetSystemTimes(out FILETIME idle, out FILETIME kernel, out FILETIME user);

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool GlobalMemoryStatusEx(ref MEMORYSTATUSEX buffer);
}

/// <summary>Reads nvidia-smi every 2 seconds in the background (only when it exists).</summary>
internal sealed class NvidiaSmi
{
    public sealed record Reading(string Name, double Load, double? Temp, double? MemUsed, double? MemTotal);

    private readonly string _path;
    private CancellationTokenSource? _cts;
    public Reading? Last { get; private set; }

    private NvidiaSmi(string path) => _path = path;

    public static NvidiaSmi? TryCreate()
    {
        var candidates = new[]
        {
            Path.Combine(Environment.SystemDirectory, "nvidia-smi.exe"),
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "NVIDIA Corporation", "NVSMI", "nvidia-smi.exe"),
        };
        var found = candidates.FirstOrDefault(File.Exists);
        return found is null ? null : new NvidiaSmi(found);
    }

    public void Start()
    {
        _cts = new CancellationTokenSource();
        _ = Task.Run(async () =>
        {
            while (!_cts.IsCancellationRequested)
            {
                try { Last = await ReadAsync(_cts.Token); }
                catch (OperationCanceledException) { return; }
                catch (Exception ex) { Log.Warn($"nvidia-smi: {ex.Message}"); Last = null; }
                try { await Task.Delay(2000, _cts.Token); } catch (OperationCanceledException) { return; }
            }
        });
    }

    public void Stop() => _cts?.Cancel();

    private async Task<Reading?> ReadAsync(CancellationToken ct)
    {
        var psi = new ProcessStartInfo(_path, "--query-gpu=name,utilization.gpu,temperature.gpu,memory.used,memory.total --format=csv,noheader,nounits")
        {
            RedirectStandardOutput = true, UseShellExecute = false, CreateNoWindow = true,
        };
        using var p = Process.Start(psi);
        if (p is null) return null;
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(ct);
        timeout.CancelAfter(3000);
        var output = await p.StandardOutput.ReadToEndAsync(timeout.Token);
        await p.WaitForExitAsync(timeout.Token);
        var line = output.Split('\n', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries).FirstOrDefault();
        if (line is null) return null;
        var f = line.Split(',', StringSplitOptions.TrimEntries);
        if (f.Length < 5) return null;
        static double? D(string s) => double.TryParse(s, NumberStyles.Float, CultureInfo.InvariantCulture, out var v) ? v : null;
        return new Reading(f[0], D(f[1]) ?? 0, D(f[2]), D(f[3]) / 1024, D(f[4]) / 1024);
    }
}

/// <summary>Minimal Performance Data Helper wrapper. Wildcard counters are read in one call, whatever processes come and go.</summary>
internal static class Pdh
{
    private const uint PDH_FMT_DOUBLE = 0x00000200;
    private const uint PDH_FMT_NOCAP100 = 0x00008000;
    private const uint PDH_MORE_DATA = 0x800007D2;

    public sealed class Query : IDisposable
    {
        private IntPtr _handle;
        public Query()
        {
            var status = PdhOpenQueryW(null, IntPtr.Zero, out _handle);
            if (status != 0) throw new InvalidOperationException($"PdhOpenQuery 0x{status:X}");
        }

        public Counter? TryAdd(string path)
        {
            var status = PdhAddEnglishCounterW(_handle, path, IntPtr.Zero, out var counter);
            if (status != 0) { Log.Warn($"counter not available: {path} (0x{status:X})"); return null; }
            return new Counter(counter);
        }

        public void Collect() => PdhCollectQueryData(_handle);

        public void Dispose()
        {
            if (_handle != IntPtr.Zero) PdhCloseQuery(_handle);
            _handle = IntPtr.Zero;
        }
    }

    public sealed class Counter
    {
        private readonly IntPtr _handle;
        internal Counter(IntPtr handle) => _handle = handle;

        public bool TryRead(out double value)
        {
            var status = PdhGetFormattedCounterValue(_handle, PDH_FMT_DOUBLE | PDH_FMT_NOCAP100, out _, out var v);
            value = v.DoubleValue;
            return status == 0 && v.CStatus is 0 or 1;
        }

        public Dictionary<string, double> ReadAll()
        {
            var result = new Dictionary<string, double>();
            uint size = 0, count = 0;
            var status = PdhGetFormattedCounterArrayW(_handle, PDH_FMT_DOUBLE | PDH_FMT_NOCAP100, ref size, ref count, IntPtr.Zero);
            if (status != PDH_MORE_DATA || size == 0) return result;
            var buffer = Marshal.AllocHGlobal((int)size);
            try
            {
                status = PdhGetFormattedCounterArrayW(_handle, PDH_FMT_DOUBLE | PDH_FMT_NOCAP100, ref size, ref count, buffer);
                if (status != 0) return result;
                var itemSize = Marshal.SizeOf<PDH_FMT_COUNTERVALUE_ITEM>();
                for (var i = 0; i < count; i++)
                {
                    var item = Marshal.PtrToStructure<PDH_FMT_COUNTERVALUE_ITEM>(buffer + i * itemSize);
                    if (item.Value.CStatus is not (0 or 1)) continue;
                    var name = Marshal.PtrToStringUni(item.Name) ?? "";
                    result[name] = result.GetValueOrDefault(name) + item.Value.DoubleValue;
                }
            }
            finally { Marshal.FreeHGlobal(buffer); }
            return result;
        }
    }

    [StructLayout(LayoutKind.Explicit)]
    private struct PDH_FMT_COUNTERVALUE
    {
        [FieldOffset(0)] public uint CStatus;
        [FieldOffset(8)] public double DoubleValue;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct PDH_FMT_COUNTERVALUE_ITEM
    {
        public IntPtr Name;
        public PDH_FMT_COUNTERVALUE Value;
    }

    [DllImport("pdh.dll", CharSet = CharSet.Unicode)]
    private static extern uint PdhOpenQueryW(string? dataSource, IntPtr userData, out IntPtr query);

    [DllImport("pdh.dll", CharSet = CharSet.Unicode)]
    private static extern uint PdhAddEnglishCounterW(IntPtr query, string path, IntPtr userData, out IntPtr counter);

    [DllImport("pdh.dll")]
    private static extern uint PdhCollectQueryData(IntPtr query);

    [DllImport("pdh.dll")]
    private static extern uint PdhCloseQuery(IntPtr query);

    [DllImport("pdh.dll")]
    private static extern uint PdhGetFormattedCounterValue(IntPtr counter, uint format, out uint type, out PDH_FMT_COUNTERVALUE value);

    [DllImport("pdh.dll", CharSet = CharSet.Unicode)]
    private static extern uint PdhGetFormattedCounterArrayW(IntPtr counter, uint format, ref uint bufferSize, ref uint itemCount, IntPtr buffer);
}
