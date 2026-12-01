(() => {
  const API = "http://localhost:8080/api";
  const message = document.querySelector("#clientPaymentsMessage");
  const list = document.querySelector("#clientPaymentsList");
  const user = window.VitaVetAuth?.getCurrentUser?.();
  const token = window.VitaVetAuth?.getToken?.();

  if (!message || !list) return;
  if (!user || user.rol !== "CLIENTE") {
    message.textContent = "Esta sección está disponible para clientes.";
    return;
  }
  if (!token) return;

  const request = async (path) => {
    let response;
    try {
      response = await fetch(`${API}${path}`, {
        headers: { Authorization: `Bearer ${token}` },
        cache: "no-store"
      });
    } catch {
      throw new Error("No se pudo conectar con el servidor. Inténtalo nuevamente.");
    }
    if (response.status === 401) {
      window.VitaVetAuth.logout();
      throw new Error("Tu sesión expiró. Inicia sesión nuevamente.");
    }
    if (!response.ok) throw new Error(response.status === 403
      ? "No tienes permiso para consultar estos pagos."
      : "No se pudieron cargar tus pagos. Inténtalo más tarde.");
    return response;
  };

  const json = async (path) => {
    const response = await request(path);
    return response.json();
  };

  const dateLabel = (value) => {
    if (!value) return "No disponible";
    const date = new Date(value.length === 10 ? `${value}T00:00:00` : value);
    if (Number.isNaN(date.getTime())) return String(value);
    return new Intl.DateTimeFormat("es-PE", { dateStyle: "medium" }).format(date);
  };
  const dateTimeLabel = (value) => {
    if (!value) return "No registrada";
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return String(value);
    return new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeStyle: "short" }).format(date);
  };
  const amountLabel = (value) => Number.isFinite(Number(value))
    ? `S/ ${Number(value).toFixed(2)}` : "No disponible";
  const statusInfo = (payment) => {
    const status = String(payment.estado || "").trim().toUpperCase();
    if (status === "VERIFICADO" || status === "PAGADO") return { label: "Verificado", className: "is-verified" };
    if (status === "RECHAZADO") return { label: "Rechazado", className: "is-rejected" };
    if (status === "PENDIENTE_VERIFICACION"
        || (status === "PENDIENTE" && String(payment.modalidad).toLowerCase() === "online"
          && payment.comprobanteRef && String(payment.metodo).toLowerCase() !== "tarjeta")) {
      return { label: "Pendiente de verificación", className: "is-verification" };
    }
    return { label: "Pendiente", className: "is-pending" };
  };
  const methodLabel = (value) => ({ yape: "Yape", plin: "Plin", tarjeta: "Tarjeta", efectivo: "Efectivo" }
    [String(value || "").toLowerCase()] || value || "No disponible");
  const modalityLabel = (value) => ({ online: "En línea", presencial: "Presencial" }
    [String(value || "").toLowerCase()] || value || "No disponible");
  const appendField = (container, label, value) => {
    const row = document.createElement("div");
    row.className = "client-payment-field";
    const key = document.createElement("span");
    key.className = "client-payment-field-label";
    key.textContent = label;
    const content = document.createElement("span");
    content.className = "client-payment-field-value";
    content.textContent = value || "No disponible";
    row.append(key, content);
    container.append(row);
  };

  const downloadPdf = async (payment, button, feedback) => {
    button.disabled = true;
    feedback.hidden = true;
    try {
      const response = await request(`/pagos/${encodeURIComponent(payment.idPago)}/pdf`);
      if (!(response.headers.get("content-type") || "").toLowerCase().includes("application/pdf")) {
        throw new Error("El servidor no devolvió una constancia PDF válida.");
      }
      const url = URL.createObjectURL(await response.blob());
      const link = document.createElement("a");
      link.href = url;
      link.download = `vitavet-pago-${payment.idPago}.pdf`;
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (error) {
      feedback.textContent = error.message;
      feedback.hidden = false;
    } finally { button.disabled = false; }
  };

  const createPaymentCard = (payment, context) => {
    const card = document.createElement("article");
    card.className = "card client-payment-card";
    const body = document.createElement("div");
    body.className = "card-body";
    const heading = document.createElement("div");
    heading.className = "client-payment-heading";
    const title = document.createElement("h2");
    const cita = context.appointments.get(Number(payment.idCita));
    const pet = cita ? context.pets.get(Number(cita.idMascota)) : null;
    title.textContent = "Pago de cita";
    const status = statusInfo(payment);
    const badge = document.createElement("span");
    badge.className = `client-payment-status ${status.className}`;
    badge.textContent = status.label;
    heading.append(title, badge);

    const fields = document.createElement("div");
    fields.className = "client-payment-fields";
    const service = cita ? context.services.get(Number(cita.idServicio)) : null;
    const citaStatus = String(cita?.estado || "").trim().toUpperCase();
    appendField(fields, "Mascota", pet?.nombre || "No disponible");
    appendField(fields, "Servicio", service?.nombre || "No disponible");
    appendField(fields, "Fecha de la cita", dateLabel(cita?.fecha));
    appendField(fields, "Fecha del pago", dateTimeLabel(payment.fechaPago));
    appendField(fields, "Método", payment.metodo
      ? `${methodLabel(payment.metodo)} · ${modalityLabel(payment.modalidad)}` : "Por elegir");
    appendField(fields, "Importe", amountLabel(payment.monto));

    const actions = document.createElement("div");
    actions.className = "client-payment-actions";
    const detailsButton = document.createElement("button");
    detailsButton.className = "btn btn-secondary";
    detailsButton.type = "button";
    detailsButton.textContent = "Ver detalles";
    const detail = document.createElement("div");
    detail.className = "client-payment-detail";
    detail.hidden = true;
    const feedback = document.createElement("p");
    feedback.className = "client-payment-feedback";
    feedback.setAttribute("role", "status");
    feedback.setAttribute("aria-live", "polite");
    feedback.hidden = true;
    let detailsLoaded = false;
    detailsButton.addEventListener("click", async () => {
      detail.hidden = !detail.hidden;
      detailsButton.textContent = detail.hidden ? "Ver detalles" : "Ocultar detalles";
      if (detail.hidden || detailsLoaded) return;
      feedback.hidden = false;
      feedback.textContent = "Cargando detalles…";
      try {
        const data = await json(`/pagos/${encodeURIComponent(payment.idPago)}`);
        appendField(detail, "Estado", statusInfo(data).label);
        appendField(detail, "Modalidad", modalityLabel(data.modalidad));
        appendField(detail, "Fecha de verificación", dateTimeLabel(data.fechaVerificacion));
        if (data.motivoRechazo) appendField(detail, "Motivo de rechazo", data.motivoRechazo);
        detailsLoaded = true;
        feedback.hidden = true;
      } catch (error) {
        feedback.textContent = error.message;
      }
    });
    const pdfButton = document.createElement("button");
    pdfButton.className = "btn btn-primary";
    pdfButton.type = "button";
    pdfButton.textContent = "Descargar constancia PDF";
    pdfButton.addEventListener("click", () => downloadPdf(payment, pdfButton, feedback));
    actions.append(detailsButton, pdfButton);
    const paymentState = String(payment.estado || "").trim().toUpperCase();
    const unconfiguredPending = paymentState === "PENDIENTE"
      && (!payment.modalidad || String(payment.modalidad).toLowerCase() === "online") && !payment.metodo
      && !payment.numeroOperacion && !payment.comprobanteRef;
    const rejectedWallet = paymentState === "RECHAZADO"
      && ["yape", "plin"].includes(String(payment.metodo || "").toLowerCase());
    if (citaStatus === "PROGRAMADA" && (unconfiguredPending || rejectedWallet)) {
      const continueButton = document.createElement("a");
      continueButton.className = "btn btn-primary";
      continueButton.href = `registro-pago.html?idCita=${encodeURIComponent(payment.idCita)}`;
      continueButton.textContent = rejectedWallet ? "Volver a enviar comprobante" : "Continuar con Yape, Plin o tarjeta";
      actions.append(continueButton);
    } else if (citaStatus === "CANCELADA") {
      const cancelledNote = document.createElement("p");
      cancelledNote.className = "client-payment-feedback";
      cancelledNote.textContent = "La cita fue cancelada. El registro de pago se conserva y no se puede continuar el pago.";
      actions.append(cancelledNote);
    }
    body.append(heading, fields, actions, detail, feedback);
    card.append(body);
    return card;
  };

  const loadPayments = async () => {
    try {
      const [payments, appointments, pets, services] = await Promise.all([
        json("/pagos"), json("/citas"), json("/mascotas"), json("/servicios")
      ]);
      if (![payments, appointments, pets, services].every(Array.isArray)) {
        throw new Error("El servidor devolvió información de pagos incompleta.");
      }
      if (!payments.length) {
        message.textContent = "Aún no tienes pagos registrados.";
        return;
      }
      const context = {
        appointments: new Map(appointments.map((item) => [Number(item.idCita), item])),
        pets: new Map(pets.map((item) => [Number(item.idMascota), item])),
        services: new Map(services.map((item) => [Number(item.idServicio), item]))
      };
      list.replaceChildren(...payments.map((payment) => createPaymentCard(payment, context)));
      list.hidden = false;
      message.hidden = true;
    } catch (error) {
      message.textContent = error.message || "No se pudieron cargar tus pagos.";
    }
  };

  loadPayments();
})();
