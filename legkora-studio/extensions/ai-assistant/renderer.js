/* AI Assistant – Beispiel-Erweiterung für Legkora Studio.
   Nutzt die Mistral API mit einem selbst eingegebenen API-Key. */
(function () {
  const ext = window.LegkoraExt;
  if (!ext) return;

  ext.onCommand((cmd) => {
    if (cmd !== "open") return;
    openPanel();
  });

  function openPanel() {
    if (document.getElementById("ai-assistant-panel")) return;
    const overlay = document.createElement("div");
    overlay.id = "ai-assistant-panel";
    overlay.className = "modal-overlay";
    overlay.innerHTML = `
      <div class="modal" style="max-width:560px">
        <h3>AI Assistant</h3>
        <p class="form-hint">Frage die KI nach Legkora/Modding. Der API-Key wird nur lokal gespeichert.</p>
        <label>API-Key (Mistral)</label>
        <input id="ai-key" type="password" style="width:100%">
        <label>Deine Frage</label>
        <textarea id="ai-prompt" rows="4" style="width:100%"
          placeholder="z. B. Wie baue ich ein Rezept für ein eigenes Item?"></textarea>
        <div id="ai-answer" style="margin-top:8px;white-space:pre-wrap"></div>
        <div class="modal-buttons">
          <button id="ai-send" class="primary">Senden</button>
          <button id="ai-close">Schließen</button>
        </div>
      </div>`;
    document.body.appendChild(overlay);

    const keyInput = overlay.querySelector("#ai-key");
    keyInput.value = ext.storage.get("apiKey", "");
    keyInput.onchange = () => ext.storage.set("apiKey", keyInput.value);
    overlay.querySelector("#ai-close").onclick = () => overlay.remove();
    overlay.querySelector("#ai-send").onclick = () => send();

    async function send() {
      const answer = overlay.querySelector("#ai-answer");
      const key = keyInput.value.trim();
      const prompt = overlay.querySelector("#ai-prompt").value.trim();
      if (!key) { answer.textContent = "Bitte zuerst einen API-Key eintragen."; return; }
      if (!prompt) return;
      answer.textContent = "KI denkt nach…";
      try {
        const r = await fetch("https://api.mistral.ai/v1/chat/completions", {
          method: "POST",
          headers: { "Content-Type": "application/json", "Authorization": "Bearer " + key },
          body: JSON.stringify({
            model: "mistral-small-latest",
            messages: [
              { role: "system", content: "Du hilfst bei Legkora Studio und dem Legkora Minecraft-Modding-Framework (JSON-Schema, Blockly-Skripte, Rezepte, Items, Blöcke). Antworte kurz und auf Deutsch." },
              { role: "user", content: prompt },
            ],
          }),
        });
        const data = await r.json();
        answer.textContent = data.choices?.[0]?.message?.content
          || data.message || JSON.stringify(data);
      } catch (e) {
        answer.textContent = "Fehler: " + e.message;
      }
    }
  }
})();
