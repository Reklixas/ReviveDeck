using System.Diagnostics;
using System.Runtime.InteropServices;

namespace ReviveDeck;

/// <summary>Runs a shortcut by id. Tablets only ever send an id; what it does is set on this PC.</summary>
public sealed class ShortcutRunner
{
    private readonly SettingsStore _config;
    public ShortcutRunner(SettingsStore config) => _config = config;

    public string? Run(string id)
    {
        var s = _config.Current.Shortcuts.FirstOrDefault(x => x.Id == id);
        if (s is null) return "unknown";
        return Run(s);
    }

    public static string? Run(Shortcut s)
    {
        try
        {
            switch (s.Kind)
            {
                case "app":
                case "url":
                    if (string.IsNullOrWhiteSpace(s.Target)) return "empty";
                    var psi = new ProcessStartInfo(Environment.ExpandEnvironmentVariables(s.Target.Trim()))
                    {
                        UseShellExecute = true,
                        Arguments = s.Kind == "app" ? Environment.ExpandEnvironmentVariables(s.Args ?? "") : "",
                    };
                    if (s.Kind == "app" && Path.IsPathRooted(psi.FileName) && File.Exists(psi.FileName))
                        psi.WorkingDirectory = Path.GetDirectoryName(psi.FileName) ?? "";
                    var started = Process.Start(psi);
                    if (s.Kind == "app") RunningApps.Launched(s.Id, started);
                    else started?.Dispose();
                    return null;
                case "keys":
                    return KeyPresser.SendCombos(s.Target);
                case "text":
                    KeyPresser.TypeString(s.Target);
                    return null;
                default:
                    return "unknown-kind";
            }
        }
        catch (Exception ex)
        {
            Log.Warn($"shortcut '{s.Label}': {ex.Message}");
            return ex.Message;
        }
    }
}

/// <summary>Key combinations ("ctrl+shift+m", "win+d, enter") and text through SendInput.</summary>
public static class KeyPresser
{
    private static readonly Dictionary<string, (ushort Vk, bool Extended)> KeyMap = BuildKeys();

    /// <returns>null when sent, else the name of the first key it did not know.</returns>
    public static string? SendCombos(string combos)
    {
        foreach (var combo in combos.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
        {
            var parts = combo.ToLowerInvariant().Split('+', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);
            var keys = new List<(ushort Vk, bool Extended)>();
            foreach (var p in parts)
            {
                if (!KeyMap.TryGetValue(p, out var k)) return $"unknown key: {p}";
                keys.Add(k);
            }
            var inputs = new List<INPUT>();
            foreach (var k in keys) inputs.Add(Key(k.Vk, k.Extended, up: false));
            for (var i = keys.Count - 1; i >= 0; i--) inputs.Add(Key(keys[i].Vk, keys[i].Extended, up: true));
            Send(inputs);
        }
        return null;
    }

    public static void TypeString(string text)
    {
        var inputs = new List<INPUT>();
        foreach (var ch in text.Replace("\r\n", "\n"))
        {
            if (ch == '\n')
            {
                inputs.Add(Key(0x0D, false, false));
                inputs.Add(Key(0x0D, false, true));
                continue;
            }
            inputs.Add(CharKey(ch, up: false));
            inputs.Add(CharKey(ch, up: true));
        }
        Send(inputs);
    }

    private static void Send(List<INPUT> inputs)
    {
        if (inputs.Count == 0) return;
        var arr = inputs.ToArray();
        var sent = SendInput((uint)arr.Length, arr, Marshal.SizeOf<INPUT>());
        if (sent != arr.Length) Log.Warn($"SendInput sent {sent}/{arr.Length} (a program running as administrator blocks input from a normal one)");
    }

    private static INPUT Key(ushort vk, bool extended, bool up) => new()
    {
        Type = 1,
        U = new InputUnion { Ki = new KEYBDINPUT { Vk = vk, Flags = (extended ? 0x0001u : 0) | (up ? 0x0002u : 0) } },
    };

    private static INPUT CharKey(char ch, bool up) => new()
    {
        Type = 1,
        U = new InputUnion { Ki = new KEYBDINPUT { Scan = ch, Flags = 0x0004u | (up ? 0x0002u : 0) } },
    };

    private static Dictionary<string, (ushort, bool)> BuildKeys()
    {
        var d = new Dictionary<string, (ushort, bool)>
        {
            ["ctrl"] = (0x11, false), ["control"] = (0x11, false), ["shift"] = (0x10, false), ["alt"] = (0x12, false),
            ["win"] = (0x5B, true), ["windows"] = (0x5B, true),
            ["enter"] = (0x0D, false), ["return"] = (0x0D, false), ["esc"] = (0x1B, false), ["escape"] = (0x1B, false),
            ["tab"] = (0x09, false), ["space"] = (0x20, false), ["backspace"] = (0x08, false),
            ["delete"] = (0x2E, true), ["del"] = (0x2E, true), ["insert"] = (0x2D, true), ["ins"] = (0x2D, true),
            ["home"] = (0x24, true), ["end"] = (0x23, true), ["pgup"] = (0x21, true), ["pageup"] = (0x21, true),
            ["pgdn"] = (0x22, true), ["pagedown"] = (0x22, true),
            ["up"] = (0x26, true), ["down"] = (0x28, true), ["left"] = (0x25, true), ["right"] = (0x27, true),
            ["printscreen"] = (0x2C, true), ["prtsc"] = (0x2C, true), ["pause"] = (0x13, false),
            ["capslock"] = (0x14, false), ["numlock"] = (0x90, true), ["scrolllock"] = (0x91, false),
            ["playpause"] = (0xB3, true), ["next"] = (0xB0, true), ["prev"] = (0xB1, true), ["stop"] = (0xB2, true),
            ["volup"] = (0xAF, true), ["voldown"] = (0xAE, true), ["mute"] = (0xAD, true),
            ["menu"] = (0x5D, true), ["apps"] = (0x5D, true),
            [";"] = (0xBA, false), ["="] = (0xBB, false), [","] = (0xBC, false), ["-"] = (0xBD, false),
            ["."] = (0xBE, false), ["/"] = (0xBF, false), ["`"] = (0xC0, false), ["["] = (0xDB, false),
            ["\\"] = (0xDC, false), ["]"] = (0xDD, false), ["'"] = (0xDE, false), ["comma"] = (0xBC, false), ["plus"] = (0xBB, false), ["minus"] = (0xBD, false),
        };
        for (var c = 'a'; c <= 'z'; c++) d[c.ToString()] = ((ushort)char.ToUpperInvariant(c), false);
        for (var c = '0'; c <= '9'; c++) d[c.ToString()] = (c, false);
        for (var i = 1; i <= 24; i++) d["f" + i] = ((ushort)(0x70 + i - 1), false);
        for (var i = 0; i <= 9; i++) d["num" + i] = ((ushort)(0x60 + i), false);
        return d;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct INPUT { public uint Type; public InputUnion U; }

    [StructLayout(LayoutKind.Explicit)]
    private struct InputUnion
    {
        [FieldOffset(0)] public MOUSEINPUT Mi;
        [FieldOffset(0)] public KEYBDINPUT Ki;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MOUSEINPUT { public int Dx, Dy; public uint MouseData, Flags, Time; public IntPtr ExtraInfo; }

    [StructLayout(LayoutKind.Sequential)]
    private struct KEYBDINPUT { public ushort Vk, Scan; public uint Flags, Time; public IntPtr ExtraInfo; }

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint count, INPUT[] inputs, int size);
}
