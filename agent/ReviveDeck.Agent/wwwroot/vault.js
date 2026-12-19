// Şifre Yöneticisi (Şifreler view): entries, CSV import/export and the tablet's unlock pattern.
(() => {
  let vault = { items: [], has: false }, editId = "", patMode = false, patFirst = "";

  async function vaultLoad() {
    try { vault = await api("/api/vault"); } catch { return; }
    if (vault.error) { $("vPatState").textContent = "Kasa açılamadı: " + vault.error; return; }
    $("vAuto").value = String(vault.autolock);
    $("vCount").textContent = vault.items.length ? vault.items.length + " kayıt" : "";
    if (!patMode) $("vPatState").textContent = vault.has ? "Tablet deseni belirlendi." : "Tablette açmak için önce bir desen belirle.";
    vaultRows();
    drawPad([]);
  }

  function vaultRows() {
    const q = $("vSearch").value.trim().toLocaleLowerCase("tr");
    const list = vault.items.filter((e) => !q || (e.title + " " + e.url + " " + e.user).toLocaleLowerCase("tr").includes(q));
    $("vList").innerHTML = list.map((e) => `
      <div class="vrow" data-id="${esc(e.id)}">
        <div class="t"><b>${esc(e.title)}</b><span>${esc(e.url)}</span></div>
        <div class="u">${esc(e.user)}</div>
        <code class="pw">••••••••</code>
        <div class="acts">
          <button class="btn ghost" data-a="show" title="Göster (10 sn)"><span class="vi" data-icon="visibility"></span></button>
          <button class="btn ghost" data-a="edit" title="Düzenle"><span class="vi" data-icon="edit"></span></button>
          <button class="btn ghost" data-a="del" title="Sil"><span class="vi" data-icon="delete"></span></button>
        </div>
      </div>`).join("") || `<p class="muted">${vault.items.length ? "Aramaya uyan kayıt yok." : "Henüz kayıt yok. Yukarıdan ekle ya da tarayıcının CSV dosyasını içe aktar."}</p>`;
    $("vList").querySelectorAll(".vi[data-icon]").forEach((el) => (el.innerHTML = iconSvg(el.dataset.icon, 18)));
  }

  $("vSearch").oninput = vaultRows;

  $("vList").onclick = async (ev) => {
    const b = ev.target.closest("[data-a]");
    if (!b) return;
    const row = b.closest(".vrow"), id = row.dataset.id, e = vault.items.find((x) => x.id === id);
    if (b.dataset.a === "show") {
      const r = await api("/api/vault/reveal?id=" + encodeURIComponent(id), { method: "POST" });
      const code = row.querySelector(".pw");
      code.textContent = r.pw || "";
      setTimeout(() => (code.textContent = "••••••••"), 10000);
    } else if (b.dataset.a === "edit") {
      editId = id;
      $("vTitle").value = e.title; $("vUrl").value = e.url; $("vUser").value = e.user; $("vPass").value = "";
      $("vPass").placeholder = "Şifre (boş bırakılırsa aynı kalır)";
      $("vSave").lastChild.textContent = "Kaydet";
      $("vEditCancel").hidden = false;
      $("vTitle").focus();
    } else if (b.dataset.a === "del") {
      if (!confirm(`"${e.title}" silinsin mi? Geri alınamaz.`)) return;
      await api("/api/vault/item?id=" + encodeURIComponent(id), { method: "DELETE" });
      vaultLoad();
    }
  };

  function formReset() {
    editId = "";
    $("vForm").reset();
    $("vPass").placeholder = "Şifre";
    $("vSave").lastChild.textContent = "Ekle";
    $("vEditCancel").hidden = true;
  }
  $("vEditCancel").onclick = formReset;

  $("vForm").onsubmit = async (ev) => {
    ev.preventDefault();
    const body = { id: editId, title: $("vTitle").value, url: $("vUrl").value, user: $("vUser").value, pass: $("vPass").value, note: "" };
    if (!body.title.trim() && !body.url.trim()) { toast("Başlık ya da adres yaz"); return; }
    if (!editId && !body.pass) { toast("Şifre yaz"); return; }
    try { await api("/api/vault/item", { method: "PUT", body }); } catch { toast("Kaydedilemedi"); return; }
    toast(editId ? "Kaydedildi" : "Eklendi");
    formReset();
    vaultLoad();
  };

  $("vImport").onchange = async () => {
    const f = $("vImport").files[0];
    $("vImport").value = "";
    if (!f) return;
    const text = await f.text();
    const res = await fetch("/api/vault/import", { method: "POST", headers: { "X-RD": "1", "Content-Type": "text/csv" }, body: text });
    const r = await res.json().catch(() => ({ error: "?" }));
    if (r.error) { toast("İçe aktarılamadı: dosyada şifre sütunu bulunamadı"); return; }
    toast(`${r.added} eklendi, ${r.updated} güncellendi${r.skipped ? ", " + r.skipped + " şifresiz satır atlandı" : ""}. CSV dosyasını silmeyi unutma.`);
    vaultLoad();
  };

  $("vExport").onclick = async () => {
    if (!confirm("Tüm şifreler düz metin bir CSV dosyasına yazılacak. Dosyayı açan herkes şifreleri görebilir. Devam edilsin mi?")) return;
    const res = await fetch("/api/vault/export", { method: "POST", headers: { "X-RD": "1" } });
    const blob = new Blob([await res.text()], { type: "text/csv" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "ReviveDeck-sifreler-" + new Date().toISOString().slice(0, 10) + ".csv";
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 2000);
  };

  $("vAuto").onchange = () => api("/api/vault/options", { method: "PUT", body: { autolock: +$("vAuto").value } }).then(() => toast("Kaydedildi"));

  // ---- the unlock pattern: 3 × 3 dots, drawn twice to set
  const pad = $("vPad"), ctx = pad.getContext("2d");
  const dot = (i) => ({ x: 40 + (i % 3) * 80, y: 40 + Math.floor(i / 3) * 80 });
  let path = [], drawing = false, pointer = null;

  function drawPad(seq, at) {
    const css = getComputedStyle(document.body);
    const accent = css.getPropertyValue("--accent").trim() || "#3dffa8", line = css.getPropertyValue("--line").trim() || "#444";
    ctx.clearRect(0, 0, 240, 240);
    ctx.globalAlpha = patMode ? 1 : 0.45;
    if (seq.length) {
      ctx.strokeStyle = accent; ctx.lineWidth = 6; ctx.lineCap = ctx.lineJoin = "round";
      ctx.beginPath();
      seq.forEach((i, k) => { const d = dot(i); k ? ctx.lineTo(d.x, d.y) : ctx.moveTo(d.x, d.y); });
      if (at) ctx.lineTo(at.x, at.y);
      ctx.stroke();
    }
    for (let i = 0; i < 9; i++) {
      const d = dot(i);
      ctx.fillStyle = seq.includes(i) ? accent : line;
      ctx.beginPath(); ctx.arc(d.x, d.y, seq.includes(i) ? 12 : 9, 0, Math.PI * 2); ctx.fill();
    }
    ctx.globalAlpha = 1;
  }

  // Same rules as the tablet's pad (VaultWidget): the whole stroke is sampled so a fast move cannot skip a dot,
  // and a dot jumped over between two others is joined too, so the same drawing gives the same pattern on both.
  function add(i) {
    if (path.includes(i)) return;
    const last = path[path.length - 1];
    if (last !== undefined) {
      const mid = (last + i) / 2, ar = Math.floor(last / 3), br = Math.floor(i / 3);
      if (Number.isInteger(mid) && (ar + br) % 2 === 0 && ((last % 3) + (i % 3)) % 2 === 0 && !path.includes(mid)) path.push(mid);
    }
    path.push(i);
  }
  function hit(ev) {
    const r = pad.getBoundingClientRect(), x = (ev.clientX - r.left) * 240 / r.width, y = (ev.clientY - r.top) * 240 / r.height;
    const from = pointer && drawing && path.length ? pointer : { x, y }, n = Math.max(1, Math.ceil(Math.hypot(x - from.x, y - from.y) / 6));
    for (let s = 1; s <= n; s++) {
      const px = from.x + (x - from.x) * s / n, py = from.y + (y - from.y) * s / n;
      for (let i = 0; i < 9; i++) { const d = dot(i); if (Math.hypot(d.x - px, d.y - py) < 24) add(i); }
    }
    pointer = { x, y };
  }
  pad.onpointerdown = (ev) => { if (!patMode) return; drawing = true; path = []; pad.setPointerCapture(ev.pointerId); hit(ev); drawPad(path, pointer); };
  pad.onpointermove = (ev) => { if (!drawing) return; hit(ev); drawPad(path, pointer); };
  pad.onpointerup = async () => {
    if (!drawing) return;
    drawing = false;
    drawPad(path);
    const seq = path.join(",");
    if (path.length < 4) { $("vPatState").textContent = "En az 4 nokta birleştir. Tekrar çiz."; return; }
    if (!patFirst) { patFirst = seq; $("vPatState").textContent = "Aynı deseni bir kez daha çiz."; setTimeout(() => drawPad([]), 400); return; }
    if (seq !== patFirst) { patFirst = ""; $("vPatState").textContent = "Desenler aynı değil. Baştan çiz."; setTimeout(() => drawPad([]), 400); return; }
    try { await api("/api/vault/pattern", { method: "POST", body: { p: seq } }); } catch { toast("Desen kaydedilemedi"); return; }
    patMode = false; patFirst = "";
    $("vPatCancel").hidden = true;
    toast("Desen kaydedildi. Açık tabletler kilitlendi.");
    vaultLoad();
  };
  $("vPatNew").onclick = () => { patMode = true; patFirst = ""; $("vPatCancel").hidden = false; $("vPatState").textContent = "Deseni çiz (en az 4 nokta)."; drawPad([]); };
  $("vPatCancel").onclick = () => { patMode = false; patFirst = ""; $("vPatCancel").hidden = true; vaultLoad(); };

  document.querySelector('.vtab[data-view="vault"]').addEventListener("click", vaultLoad);
  if (!$("viewVault").hidden) vaultLoad();
})();
