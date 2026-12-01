(() => {
  if (new URLSearchParams(window.location.search).get("seccion") !== "pagos") return;
  const user = window.VitaVetAuth?.getCurrentUser?.();
  const token = window.VitaVetAuth?.getToken?.();
  if (!user || user.rol !== "ADMIN" || !token) return;

  const tableBody = document.querySelector("#paymentsTableBody");
  const feedback = document.querySelector("#paymentsFeedback");
  const counter = document.querySelector("#countPagos");
  let payments = [];
  let appointments = [];
  let pets = [];
  let customers = [];
  let services = [];
  let veterinarians = [];
  let petById = new Map();
  let customerById = new Map();
  let serviceById = new Map();
  let veterinarianById = new Map();
  let appointmentById = new Map();

  const showFeedback = (message, isError = false) => {
    feedback.textContent = message;
    feedback.hidden = false;
    feedback.classList.toggle("is-error", isError);
  };
  const request = async (resource, options = {}) => {
    const response = await fetch(`http://localhost:8080/api/${resource}`, {
      ...options,
      headers: { Authorization: `Bearer ${token}`, ...(options.body ? { "Content-Type": "application/json" } : {}), ...options.headers }
    });
    if (response.status === 401) { window.VitaVetAuth.logout(); throw new Error("La sesión expiró."); }
    if (!response.ok) {
      const error = new Error(response.status === 403 ? "No tienes permisos para realizar esta acción."
        : response.status === 404 ? "El pago o recurso relacionado no existe."
          : response.status === 409 ? "El pago ya fue procesado." : "No se pudo completar la operación.");
      error.status = response.status;
      throw error;
    }
    if (response.status === 204) return null;
    return response.json();
  };
  const addCell = (row, value) => {
    const cell = document.createElement("td");
    cell.textContent = value === undefined || value === null || value === "" ? "—" : String(value);
    row.append(cell);
    return cell;
  };
  const displayState = (payment) => ({
    VERIFICADO: "Verificado",
    RECHAZADO: "Rechazado",
    PENDIENTE: "Pendiente",
    PENDIENTE_VERIFICACION: "Pendiente de verificación",
    PAGADO: "Pagado",
    CANCELADO: "Cancelado"
  }[String(payment.estado || "").toUpperCase()] || payment.estado || "No disponible");
  const pending = (payment) => ["PENDIENTE_VERIFICACION", "PENDIENTE"].includes(String(payment.estado || "").toUpperCase());
  const formatAmount = (value) => {
    const amount = Number(value);
    return Number.isFinite(amount) ? `S/ ${amount.toFixed(2)}` : "No disponible";
  };
  const dateTime = (appointment) => appointment
    ? `${appointment.fecha || "Sin fecha"} ${String(appointment.hora || "").slice(0, 5)}`.trim()
    : "No disponible";

  const download = async (paymentId, kind, filename) => {
    const response = await fetch(`http://localhost:8080/api/pagos/${encodeURIComponent(paymentId)}/${kind}`, {
      headers: { Authorization: `Bearer ${token}` }, cache: "no-store"
    });
    if (!response.ok) throw new Error(response.status === 404 ? "No hay comprobante disponible." : "No se pudo descargar el archivo.");
    const blob = await response.blob();
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = filename;
    link.rel = "noopener";
    link.click();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  const verify = async (payment, state, reason = "") => {
    try {
      await request(`pagos/${encodeURIComponent(payment.idPago)}/verificacion`, {
        method: "POST", body: JSON.stringify({ estado: state, motivo: reason })
      });
      showFeedback(state === "VERIFICADO" ? "Pago verificado correctamente." : "Pago rechazado correctamente.");
      await loadData();
    } catch (error) { showFeedback(error.message, true); }
  };

  const renderPayments = () => {
    if (!payments.length) {
      tableBody.innerHTML = '<tr><td colspan="11" class="admin-table-message">No hay pagos registrados.</td></tr>';
      return;
    }
    const rows = payments.map((payment) => {
      const row = document.createElement("tr");
      const appointment = appointmentById.get(String(payment.idCita));
      const pet = appointment ? petById.get(String(appointment.idMascota)) : null;
      const customer = pet ? customerById.get(String(pet.idUsuario)) : null;
      const service = appointment ? serviceById.get(String(appointment.idServicio)) : null;
      const veterinarian = appointment ? veterinarianById.get(String(appointment.idVeterinario)) : null;
      addCell(row, `VV-PAG-${String(payment.idPago).padStart(6, "0")}`);
      addCell(row, customer ? `${customer.nombre} ${customer.apellido}` : "No disponible");
      addCell(row, pet?.nombre);
      addCell(row, `#${payment.idCita} · ${service?.nombre || "Servicio no disponible"} · ${dateTime(appointment)}`);
      addCell(row, veterinarian ? `${veterinarian.nombre} ${veterinarian.apellido}` : "No disponible");
      addCell(row, String(payment.metodo || "").toLocaleUpperCase("es"));
      addCell(row, formatAmount(payment.monto));
      addCell(row, payment.numeroOperacion);

      const proofCell = addCell(row, "");
      if (payment.comprobanteRef) {
        const image = document.createElement("img");
        image.className = "admin-payment-proof-preview";
        image.alt = `Comprobante del pago ${payment.idPago}`;
        image.hidden = true;
        image.style.maxWidth = "180px";
        image.style.maxHeight = "180px";
        image.style.objectFit = "contain";
        const proofButton = document.createElement("button");
        proofButton.type = "button";
        proofButton.className = "admin-user-action";
        proofButton.textContent = "Ver comprobante";
        proofButton.addEventListener("click", async () => {
          if (!image.src || image.src === window.location.href) {
            try {
              const response = await fetch(`http://localhost:8080/api/pagos/${encodeURIComponent(payment.idPago)}/comprobante`, {
                headers: { Authorization: `Bearer ${token}` }, cache: "no-store"
              });
              if (!response.ok) throw new Error("No se pudo cargar el comprobante.");
              image.src = URL.createObjectURL(await response.blob());
            } catch (error) { showFeedback(error.message, true); return; }
          }
          image.hidden = !image.hidden;
          proofButton.textContent = image.hidden ? "Ver comprobante" : "Ocultar comprobante";
        });
        proofCell.append(proofButton, image);
      } else proofCell.textContent = "Sin comprobante";

      const cardRequest = String(payment.metodo || "").toLowerCase() === "tarjeta";
      const unconfiguredPending = pending(payment) && (!payment.modalidad || !payment.metodo);
      const paymentState = unconfiguredPending
        ? "Pendiente de selección de método"
        : pending(payment) && cardRequest
        ? "Solicitud pendiente: no hay pasarela de tarjeta"
        : String(payment.estado || "").toUpperCase() === "PENDIENTE" && payment.comprobanteRef
          ? "Pendiente de verificación" : displayState(payment);
      addCell(row, payment.motivoRechazo
        ? `${paymentState}: ${payment.motivoRechazo}` : paymentState);
      const actions = document.createElement("td");
      const pdfButton = document.createElement("button");
      pdfButton.type = "button";
      pdfButton.className = "admin-user-action";
      pdfButton.textContent = "PDF";
      pdfButton.addEventListener("click", async () => {
        try { await download(payment.idPago, "pdf", `vitavet-pago-${payment.idPago}.pdf`); }
        catch (error) { showFeedback(error.message, true); }
      });
      actions.append(pdfButton);
      if (pending(payment) && unconfiguredPending) {
        const waiting = document.createElement("span");
        waiting.className = "admin-eyebrow";
        waiting.textContent = "Esperando método de pago";
        actions.append(waiting);
      } else if (pending(payment)) {
        const reject = document.createElement("button");
        reject.type = "button";
        reject.className = "admin-user-action is-danger";
        reject.textContent = "Rechazar";
        reject.addEventListener("click", () => {
          const reason = window.prompt("Indica el motivo del rechazo (máximo 500 caracteres):");
          if (reason === null) return;
          if (!reason.trim() || reason.trim().length > 500) {
            showFeedback("El motivo es obligatorio y debe tener hasta 500 caracteres.", true);
            return;
          }
          verify(payment, "RECHAZADO", reason.trim());
        });
        if (cardRequest) {
          reject.title = "No se puede verificar un cobro con tarjeta sin una pasarela integrada.";
          actions.append(reject);
        } else {
          const approve = document.createElement("button");
          approve.type = "button";
          approve.className = "admin-user-action";
          approve.textContent = "Aprobar";
          approve.addEventListener("click", () => verify(payment, "VERIFICADO"));
          actions.append(approve, reject);
        }
      }
      row.append(actions);
      return row;
    });
    tableBody.replaceChildren(...rows);
  };

  async function loadData() {
    tableBody.innerHTML = '<tr><td colspan="11" class="admin-table-message">Cargando pagos...</td></tr>';
    try {
      [payments, appointments, pets, customers, services, veterinarians] = await Promise.all([
        request("pagos"), request("citas"), request("mascotas"), request("usuarios"), request("servicios"), request("veterinarios")
      ]);
      if (![payments, appointments, pets, customers, services, veterinarians].every(Array.isArray)) {
        throw new Error("El servidor devolvió una respuesta no válida.");
      }
      appointmentById = new Map(appointments.map((item) => [String(item.idCita), item]));
      petById = new Map(pets.map((item) => [String(item.idMascota), item]));
      customerById = new Map(customers.map((item) => [String(item.idUsuario), item]));
      serviceById = new Map(services.map((item) => [String(item.idServicio), item]));
      veterinarianById = new Map(veterinarians.map((item) => [String(item.idVeterinario), item]));
      if (counter) counter.textContent = String(payments.length);
      renderPayments();
    } catch (error) {
      tableBody.innerHTML = '<tr><td colspan="11" class="admin-table-message">No se pudieron cargar los pagos.</td></tr>';
      showFeedback(error.message || "No se pudieron cargar los pagos.", true);
    }
  }
  loadData();
})();
