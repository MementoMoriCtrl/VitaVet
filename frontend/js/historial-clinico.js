(() => {
  const button = document.querySelector("#downloadClinicalHistory");
  const message = document.querySelector("#clinicalHistoryMessage");
  const petId = new URLSearchParams(window.location.search).get("mascota");
  const token = window.VitaVetAuth?.getToken?.() || sessionStorage.getItem("vitaVetToken");
  if (!button || !message || !/^\d+$/.test(petId || "") || !token) return;

  button.hidden = false;
  button.addEventListener("click", async () => {
    button.disabled = true;
    message.hidden = false;
    message.textContent = "Preparando el historial clínico…";
    try {
      const base = `http://localhost:8080/api/mascotas/${encodeURIComponent(petId)}/historial`;
      const historyResponse = await fetch(base, { headers: { Authorization: `Bearer ${token}` } });
      if (historyResponse.status === 401) { window.VitaVetAuth.logout(); return; }
      if (!historyResponse.ok) throw new Error("No se pudo consultar el historial clínico de esta mascota.");
      const history = await historyResponse.json();
      if (!Array.isArray(history.registros)) throw new Error("El historial recibido no tiene un formato válido.");

      const pdfResponse = await fetch(`${base}/pdf`, { headers: { Authorization: `Bearer ${token}` } });
      if (pdfResponse.status === 401) { window.VitaVetAuth.logout(); return; }
      if (!pdfResponse.ok) throw new Error("No se pudo generar el PDF del historial clínico.");
      const url = URL.createObjectURL(await pdfResponse.blob());
      const link = document.createElement("a");
      link.href = url;
      link.download = `historial-clinico-${history.idMascota}.pdf`;
      link.click();
      URL.revokeObjectURL(url);
      message.textContent = "El historial clínico se descargó correctamente.";
    } catch (error) {
      message.textContent = error.message || "No se pudo descargar el historial clínico.";
    } finally {
      button.disabled = false;
    }
  });
})();
