/* Estado temporal compartido por las etapas del registro de citas. */
const formatBookingPetAge = (years, months = 0) => {
  const yearCount = Number(years);
  const monthCount = Number(months || 0);
  const parts = [];
  if (Number.isFinite(yearCount) && (yearCount > 0 || monthCount === 0)) parts.push(`${yearCount} ${yearCount === 1 ? "año" : "años"}`);
  if (Number.isFinite(monthCount) && monthCount > 0) parts.push(`${monthCount} ${monthCount === 1 ? "mes" : "meses"}`);
  return parts.join(" y ");
};
const bookingStorageKey = "vitaVetBooking";

// Lee la reserva temporal compartida entre las etapas.
const readBookingState = () => {
  try {
    const state = JSON.parse(sessionStorage.getItem(bookingStorageKey));
    return state && typeof state === "object" ? state : {};
  } catch {
    return {};
  }
};

// Guarda en sessionStorage los cambios seleccionados en cada etapa.
const saveBookingState = (updates) => {
  const nextState = { ...readBookingState(), ...updates };
  sessionStorage.setItem(bookingStorageKey, JSON.stringify(nextState));
  return nextState;
};

const prepareBookingEntry = () => {
  // Una reserva nueva conserva la mascota; retomar conserva el estado existente.
  if (!window.location.pathname.endsWith("/registro-cita.html")) return;
  const query = new URLSearchParams(window.location.search);
  if (!query.has("retomar")) {
    sessionStorage.setItem(bookingStorageKey, JSON.stringify({}));
    query.set("retomar", "1");
    window.history.replaceState(null, "", `?${query.toString()}`);
  }
};

const calendarMonthNames = ["enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre"];
const calendarWeekdays = ["LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB", "DOM"];
// Acepta fechas válidas del calendario en el formato usado por la reserva.
const parseBookingDate = (date) => {
  const match = /^(\d{2}) ([a-záéíóú]+) (\d{4})$/i.exec(date || "");
  if (!match) return null;
  const day = Number(match[1]);
  const month = calendarMonthNames.indexOf(match[2].toLocaleLowerCase("es"));
  const year = Number(match[3]);
  if (month < 0 || day < 1 || day > new Date(year, month + 1, 0).getDate()) return null;
  return { day, month, year };
};
const toApiBookingDate = (date) => {
  const parsed = parseBookingDate(date);
  return parsed
    ? `${parsed.year}-${String(parsed.month + 1).padStart(2, "0")}-${String(parsed.day).padStart(2, "0")}`
    : undefined;
};
const toApiBookingTime = (time) => {
  const match = /^(\d{1,2}):(\d{2}) (AM|PM)$/i.exec(time || "");
  if (!match) return undefined;
  let hour = Number(match[1]);
  if (match[3].toUpperCase() === "PM" && hour < 12) hour += 12;
  if (match[3].toUpperCase() === "AM" && hour === 12) hour = 0;
  return `${String(hour).padStart(2, "0")}:${match[2]}:00`;
};
const isValidBookingDate = (date) => {
  const bookingDate = parseBookingDate(date);
  if (!bookingDate) return false;
  const today = new Date();
  const bookingDay = bookingDate.year * 10000 + (bookingDate.month + 1) * 100 + bookingDate.day;
  const currentDay = today.getFullYear() * 10000 + (today.getMonth() + 1) * 100 + today.getDate();
  return bookingDay >= currentDay;
};
const isValidBookingTime = (time) => /^\d{2}:\d{2} (AM|PM)$/.test(time || "") && Boolean(toApiBookingTime(time));
const normalizePaymentMode = (value) => (["now", "clinic"].includes(value) ? value : undefined);
const normalizePaymentMethod = (value) => {
  if (["yape", "plin", "tarjeta"].includes(String(value || "").toLocaleLowerCase("es"))) {
    return String(value).toLocaleLowerCase("es");
  }
  const normalized = (value || "").toLocaleLowerCase("es");
  if (normalized.includes("tarjeta") || normalized === "card") return "tarjeta";
  if (normalized.includes("plin")) return "plin";
  if (normalized.includes("yape")) return "yape";
  return undefined;
};

const isValidBackendId = (value) => Number.isInteger(Number(value)) && Number(value) > 0;
const bookingApiBase = "http://localhost:8080/api";
const requestBookingApi = async (token, endpoint, options = {}) => {
  const headers = { Authorization: `Bearer ${token}`, ...(options.body ? { "Content-Type": "application/json" } : {}) };
  const response = await fetch(`${bookingApiBase}${endpoint}`, { ...options, headers });
  const responseText = await response.text();
  let data = null;
  if (responseText.trim()) {
    try { data = JSON.parse(responseText); } catch { data = null; }
  }
  if (!response.ok) {
    const error = new Error(data?.detail || data?.message || `HTTP ${response.status}`);
    error.status = response.status;
    throw error;
  }
  return data;
};
const requestBookingMultipart = async (token, endpoint, body) => {
  let response;
  try {
    response = await fetch(`${bookingApiBase}${endpoint}`, {
      method: "POST", headers: { Authorization: `Bearer ${token}` }, body
    });
  } catch {
    throw new TypeError("No se pudo conectar con el servidor.");
  }
  const responseText = await response.text();
  let data = null;
  if (responseText.trim()) {
    try { data = JSON.parse(responseText); } catch { data = null; }
  }
  if (!response.ok) {
    const error = new Error(data?.detail || data?.message || `HTTP ${response.status}`);
    error.status = response.status;
    throw error;
  }
  return data;
};

const getMissingBookingStep = (state) => {
  if (!isValidBackendId(state.idMascota) || !state.petName) return { label: "la mascota", href: "registro-cita.html?retomar=1" };
  if (!isValidBackendId(state.idServicio) || !state.service || !Number.isFinite(Number(state.servicePrice))) {
    return { label: "el servicio", href: "registro-servicio.html" };
  }
  if (!isValidBackendId(state.idVeterinario) || !state.veterinarian || !state.veterinarianSpecialty) {
    return { label: "el veterinario", href: "registro-veterinario.html" };
  }
  if (!isValidBookingDate(state.date)) return { label: "la fecha", href: "registro-fecha-hora.html" };
  if (!isValidBookingTime(state.time) || state.timeAvailable !== true) return { label: "la hora", href: "registro-fecha-hora.html" };
  const paymentType = normalizePaymentMode(state.paymentType);
  if (!paymentType) return { label: "la modalidad de pago", href: "registro-pago.html" };
  if (paymentType === "now" && !normalizePaymentMethod(state.paymentMethod)) {
    return { label: "el método de pago", href: "registro-pago.html" };
  }
  return null;
};

const restoreRadio = (name, value) => {
  document.querySelectorAll(`input[name="${name}"]`).forEach((input) => {
    input.checked = Boolean(value && input.value === value);
    input.closest(".booking-option")?.classList.toggle("is-selected", input.checked);
  });
};

// Refleja en cada etapa los datos guardados de la reserva.
const updateBookingSummaries = (state) => {
  const pending = "Pendiente de selección";
  const pet = state.petName ? {
    name: state.petName,
    image: state.petImage,
    photoUrl: state.petPhotoUrl,
    description: state.petDescription || "Mascota"
  } : null;
  document.querySelectorAll(".booking-summary-pet").forEach((summary) => {
    const image = summary.querySelector(".booking-summary-image");
    const name = summary.querySelector(".booking-summary-pet-name");
    const details = summary.querySelector(".booking-summary-pet-details");
    if (image && pet?.image) {
      const fallback = `../assets/images/mascotas/${pet.image}`;
      image.alt = `${pet.name}, ${pet.description}`;
      if (window.VitaVetPetPhotos) {
        window.VitaVetPetPhotos.setImage(image, pet.photoUrl, fallback, image.alt);
      } else {
        image.src = fallback;
      }
    }
    if (image) image.hidden = !pet?.image;
    if (name) name.textContent = pet?.name || pending;
    if (details) details.textContent = pet?.description || pending;
  });

  document.querySelectorAll(".booking-summary-row").forEach((row) => {
    const label = row.querySelector(".booking-summary-label")?.textContent.trim();
    const value = row.querySelector(".booking-summary-value");
    if (!value) return;
    const paymentType = normalizePaymentMode(state.paymentType);
    const paymentMethod = normalizePaymentMethod(state.paymentMethod);
    const values = {
      Servicio: state.service,
      Veterinario: state.veterinarian,
      Fecha: state.date,
      Hora: state.time,
      "Fecha y hora": state.date || state.time
        ? `${state.date || pending}, ${state.time || pending}`
        : pending,
      Especialidad: state.veterinarianSpecialty,
      "Modalidad de pago": paymentType === "now"
        ? "Pagar ahora"
        : paymentType === "clinic" ? "Pagar en la clínica" : undefined,
      "Método de pago": paymentType === "now"
        ? paymentMethod === "yape" ? "Yape" : paymentMethod === "plin" ? "Plin"
          : paymentMethod === "tarjeta" ? "Tarjeta" : undefined
        : undefined,
      "Precio estimado": state.price
    };
    if (label === "Método de pago") row.style.display = paymentType === "clinic" ? "none" : "";
    if (Object.prototype.hasOwnProperty.call(values, label)) value.textContent = values[label] || pending;
  });

  document.querySelectorAll(".booking-summary-total span:last-child").forEach((total) => {
    total.textContent = state.price || pending;
  });
  const paymentButton = document.querySelector('a[href="registro-confirmacion.html"]');
  if (paymentButton && state.price) paymentButton.textContent = normalizePaymentMode(state.paymentType) === "clinic"
    ? "Registrar cita y pago pendiente" : "Registrar cita y pago pendiente de verificación";
  const confirmationText = document.querySelector(".booking-confirmation-text");
  if (confirmationText && state.createdAppointment) {
    confirmationText.textContent = `La cita de ${pet?.name || pending} fue registrada correctamente.`;
  }
};

const syncBookingSelections = () => {
  prepareBookingEntry();
  let state = readBookingState();

  // Adapta la estructura anterior (modalidad en paymentMethod y tipo en paymentType)
  // a la estructura actual sin perder las selecciones ya guardadas.
  const previousMode = normalizePaymentMode(state.paymentMethod)
    || normalizePaymentMode(state.paymentType)
    || (state.paymentMethod === "on" ? "now" : undefined);
  const previousMethod = normalizePaymentMethod(state.paymentMethod) || normalizePaymentMethod(state.paymentType);
  const paymentMigration = {};
  if (previousMode && state.paymentType !== previousMode) paymentMigration.paymentType = previousMode;
  if (previousMethod && state.paymentMethod !== previousMethod) paymentMigration.paymentMethod = previousMethod;
  if (Object.keys(paymentMigration).length) state = saveBookingState(paymentMigration);

  restoreRadio("pet", state.idMascota);
  restoreRadio("service", state.idServicio);
  restoreRadio("veterinarian", state.idVeterinario);
  if (state.paymentType) restoreRadio("paymentType", state.paymentType);

  const selectedPet = document.querySelector('input[name="pet"]:checked');
  const selectedService = document.querySelector('input[name="service"]:checked');
  const selectedPaymentType = document.querySelector('input[name="paymentType"]:checked');
  const updates = {};
  if (selectedPet) {
    updates.idMascota = Number(selectedPet.value);
  }
  if (selectedService) {
    updates.idServicio = Number(selectedService.value);
  }
  if (selectedPaymentType) updates.paymentType = selectedPaymentType.value;

  const dateGrid = document.querySelector(".booking-date-grid");
  const timeGrid = document.querySelector(".booking-time-grid");
  if (dateGrid && !isValidBookingDate(state.date)) {
    updates.date = undefined;
    updates.fecha = undefined;
  } else if (dateGrid && state.fecha !== toApiBookingDate(state.date)) {
    updates.fecha = toApiBookingDate(state.date);
  }
  if (timeGrid && !isValidBookingTime(state.time)) {
    updates.time = undefined;
    updates.hora = undefined;
    updates.timeAvailable = false;
  } else if (timeGrid && state.hora !== toApiBookingTime(state.time)) {
    updates.hora = toApiBookingTime(state.time);
  }
  const paymentMethodButtons = document.querySelectorAll(".booking-payment-method");
  if (selectedPaymentType?.value === "clinic") {
    updates.paymentMethod = "";
  } else if (paymentMethodButtons.length && !normalizePaymentMethod(state.paymentMethod)) {
    const initiallySelectedMethod = Array.from(paymentMethodButtons).find((button) => button.getAttribute("aria-pressed") === "true")
      || paymentMethodButtons[0];
    updates.paymentMethod = initiallySelectedMethod.dataset.paymentMethod;
  }
  if (Object.keys(updates).length) state = saveBookingState(updates);

  let dateChoices = [];
  let timeChoices = Array.from(document.querySelectorAll(".booking-time-grid [data-time]"));
  let availabilityRequestId = 0;
  const reflectCalendarSelection = (currentState) => {
    dateChoices.forEach((button) => {
      const selected = button.dataset.date === currentState.date;
      button.classList.toggle("is-selected", selected);
      button.setAttribute("aria-pressed", String(selected));
    });
    timeChoices.forEach((button) => {
      const selected = button.dataset.time === currentState.time;
      button.classList.toggle("is-selected", selected);
      button.setAttribute("aria-pressed", String(selected));
    });
    const selectedDateLabel = document.querySelector(".booking-date-summary .booking-option-description");
    if (selectedDateLabel) selectedDateLabel.textContent = currentState.date || "Pendiente de selección";
    updateBookingSummaries(currentState);
  };

  const availabilityGrid = document.querySelector(".booking-time-grid");
  let availabilityMessage = document.querySelector("#bookingAvailabilityMessage");
  if (availabilityGrid) {
    availabilityGrid.replaceChildren();
    const legend = document.createElement("div");
    legend.className = "booking-time-legend";
    legend.setAttribute("aria-label", "Leyenda de disponibilidad");
    legend.innerHTML = '<span><i class="booking-time-legend-dot is-available" aria-hidden="true"></i>Disponible</span><span><i class="booking-time-legend-dot is-occupied" aria-hidden="true"></i>Ocupado</span>';
    availabilityGrid.insertAdjacentElement("afterend", legend);
    if (!availabilityMessage) {
      availabilityMessage = document.createElement("p");
      availabilityMessage.id = "bookingAvailabilityMessage";
      availabilityMessage.className = "booking-clinic-message";
      availabilityMessage.setAttribute("role", "status");
      availabilityMessage.setAttribute("aria-live", "polite");
      legend.insertAdjacentElement("afterend", availabilityMessage);
    }
  }
  const refreshBookingAvailability = async (options = {}) => {
    const requestId = ++availabilityRequestId;
    const current = readBookingState();
    if (!availabilityGrid) return [];
    if (!isValidBackendId(current.idServicio) || !isValidBackendId(current.idVeterinario)
      || !isValidBookingDate(current.date)) {
      availabilityGrid.replaceChildren();
      timeChoices = [];
      if (availabilityMessage) {
        availabilityMessage.textContent = "Selecciona un servicio, veterinario y fecha para consultar los horarios.";
        availabilityMessage.hidden = false;
      }
      return [];
    }
    const token = sessionStorage.getItem("vitaVetToken");
    if (!token) {
      if (availabilityMessage) {
        availabilityMessage.textContent = "Tu sesión no es válida. Inicia sesión nuevamente.";
        availabilityMessage.hidden = false;
      }
      return [];
    }
    if (availabilityMessage && !options.preserveMessage) {
      availabilityMessage.textContent = "Consultando disponibilidad...";
      availabilityMessage.hidden = false;
    }
    if (current.time) saveBookingState({ timeAvailable: false });
    try {
      const params = new URLSearchParams({
        idVeterinario: String(current.idVeterinario),
        fecha: toApiBookingDate(current.date),
        idServicio: String(current.idServicio)
      });
      const slots = await requestBookingApi(token, `/citas/disponibilidad?${params}`);
      if (requestId !== availabilityRequestId) return [];
      if (!Array.isArray(slots)) throw new Error("La disponibilidad recibida no es válida.");
      availabilityGrid.replaceChildren();
      slots.forEach((slot) => {
        const time = formatApiTime(slot.hora, "");
        if (!time) return;
        const button = document.createElement("button");
        button.type = "button";
        button.className = `booking-choice booking-time-choice ${slot.disponible ? "is-available" : "is-occupied"}`;
        button.dataset.time = time;
        button.disabled = !slot.disponible;
        button.setAttribute("aria-pressed", "false");
        button.setAttribute("aria-label", slot.disponible ? `${time}, disponible` : `${time}, ocupado`);
        button.textContent = slot.disponible ? time : `${time} · Ocupado`;
        if (slot.disponible) {
          button.addEventListener("click", () => {
            const next = saveBookingState({ time, hora: toApiBookingTime(time), timeAvailable: true,
              createdAppointment: null, createdPayment: null, idCita: undefined });
            reflectCalendarSelection(next);
            if (availabilityMessage) availabilityMessage.hidden = true;
          });
        }
        availabilityGrid.append(button);
      });
      timeChoices = Array.from(availabilityGrid.querySelectorAll("[data-time]"));
      const freshState = readBookingState();
      const selectedSlot = slots.find((slot) => formatApiTime(slot.hora, "") === freshState.time);
      if (selectedSlot?.disponible) {
        saveBookingState({ timeAvailable: true });
      } else {
        if (freshState.time) saveBookingState({ time: undefined, hora: undefined, timeAvailable: false });
      }
      reflectCalendarSelection(readBookingState());
      const hasAvailable = slots.some((slot) => slot.disponible);
      if (availabilityMessage) {
        availabilityMessage.textContent = slots.length && !hasAvailable
          ? "No hay horarios disponibles para esta fecha y servicio. Los horarios ocupados aparecen en rojo."
          : slots.length ? "Selecciona un horario disponible. Los horarios ocupados aparecen en rojo."
            : "No hay horarios que permitan completar este servicio dentro del horario de atención.";
        availabilityMessage.hidden = false;
      }
      return slots;
    } catch (error) {
      if (requestId !== availabilityRequestId) return [];
      if (availabilityMessage) {
        availabilityMessage.textContent = error.status === 401
          ? "Tu sesión ya no es válida. Inicia sesión nuevamente."
          : "No se pudo consultar la disponibilidad. Inténtalo nuevamente.";
        availabilityMessage.hidden = false;
      }
      availabilityGrid.replaceChildren();
      timeChoices = [];
      return [];
    }
  };

  const monthTitle = document.querySelector("#bookingMonthTitle");
  const previousMonthButton = document.querySelector("#previousBookingMonth");
  const nextMonthButton = document.querySelector("#nextBookingMonth");
  const selectedCalendarDate = parseBookingDate(state.date);
  const today = new Date();
  let calendarYear = selectedCalendarDate?.year ?? today.getFullYear();
  let calendarMonth = selectedCalendarDate?.month ?? today.getMonth();

  // Genera el calendario del mes y restaura la selección guardada.
  const renderCalendar = () => {
    if (!dateGrid) return;
    if (monthTitle) {
      const monthTitleText = calendarMonthNames[calendarMonth];
      monthTitle.textContent = `${monthTitleText[0].toLocaleUpperCase("es")}${monthTitleText.slice(1)} ${calendarYear}`;
    }
    dateGrid.replaceChildren();
    const firstWeekday = (new Date(calendarYear, calendarMonth, 1).getDay() + 6) % 7;
    const daysInMonth = new Date(calendarYear, calendarMonth + 1, 0).getDate();
    for (let empty = 0; empty < firstWeekday; empty++) {
      const blank = document.createElement("span");
      blank.className = "booking-calendar-empty";
      blank.setAttribute("aria-hidden", "true");
      dateGrid.append(blank);
    }
    for (let day = 1; day <= daysInMonth; day++) {
      const date = `${String(day).padStart(2, "0")} ${calendarMonthNames[calendarMonth]} ${calendarYear}`;
      const button = document.createElement("button");
      button.className = "booking-choice booking-date-choice";
      button.type = "button";
      button.dataset.date = date;
      const businessDay = new Date(calendarYear, calendarMonth, day).getDay() !== 0;
      button.disabled = !isValidBookingDate(date) || !businessDay;
      button.setAttribute("aria-label", date);
      button.setAttribute("aria-pressed", "false");
      const weekday = calendarWeekdays[(firstWeekday + day - 1) % 7];
      const weekdayLabel = document.createElement("span");
      weekdayLabel.className = "booking-choice-day";
      weekdayLabel.textContent = weekday;
      const dateLabel = document.createElement("span");
      dateLabel.className = "booking-choice-date";
      dateLabel.textContent = String(day).padStart(2, "0");
      button.append(weekdayLabel, dateLabel);
      button.addEventListener("click", () => {
        if (!isValidBookingDate(button.dataset.date) || !businessDay) return;
        state = saveBookingState({ date: button.dataset.date, fecha: toApiBookingDate(button.dataset.date),
          time: undefined, hora: undefined, timeAvailable: false,
          createdAppointment: null, createdPayment: null, idCita: undefined });
        reflectCalendarSelection(state);
        refreshBookingAvailability();
      });
      dateGrid.append(button);
    }
    dateChoices = dateGrid.querySelectorAll("[data-date]");
    reflectCalendarSelection(readBookingState());
  };

  // Cambia el mes visible y vuelve a generar sus días.
  const changeCalendarMonth = (offset) => {
    const nextMonth = new Date(calendarYear, calendarMonth + offset, 1);
    calendarYear = nextMonth.getFullYear();
    calendarMonth = nextMonth.getMonth();
    renderCalendar();
  };

  previousMonthButton?.addEventListener("click", () => changeCalendarMonth(-1));
  nextMonthButton?.addEventListener("click", () => changeCalendarMonth(1));
  renderCalendar();

  if (dateGrid || timeGrid) {
    reflectCalendarSelection(state);
    refreshBookingAvailability();
  }
  window.addEventListener("vitaVetBookingChanged", () => refreshBookingAvailability());

  document.querySelectorAll('input[name="paymentType"]').forEach((input) => {
    input.addEventListener("change", () => {
      document.querySelectorAll(`input[name="${input.name}"]`).forEach((option) => {
        option.closest(".booking-option")?.classList.toggle("is-selected", option.checked);
      });
      const changed = { paymentType: input.value };
      if (input.value === "clinic") changed.paymentMethod = "";
      updateBookingSummaries(saveBookingState(changed));
    });
  });

  const onlinePaymentSection = document.querySelector("#onlinePaymentSection");
  const clinicPaymentMessage = document.querySelector("#clinicPaymentMessage");
  const confirmBookingButton = document.querySelector("#confirmBookingButton");
  const paymentResumeId = window.location.pathname.endsWith("/registro-pago.html")
    ? new URLSearchParams(window.location.search).get("idCita") : null;
  let paymentResumeReady = !paymentResumeId;
  const paymentAmount = document.querySelector("#paymentAmount");
  const paymentReference = document.querySelector("#paymentReference");
  const paymentInstructions = document.querySelector("#paymentInstructions");
  const paymentQrCanvas = document.querySelector("#paymentQrCanvas");
  const paymentQrImage = document.querySelector("#paymentQrImage");
  const paymentQrFigure = document.querySelector("#paymentQrFigure");
  const paymentQrCaption = document.querySelector("#paymentQrCaption");
  const transferPaymentFields = document.querySelector("#transferPaymentFields");
  const cardPaymentFields = document.querySelector("#cardPaymentFields");
  const cardNumberInput = document.querySelector("#cardNumber");
  const cardHolderInput = document.querySelector("#cardHolder");
  const cardExpiryInput = document.querySelector("#cardExpiry");
  const cardCvvInput = document.querySelector("#cardCvv");
  const operationInput = document.querySelector("#paymentOperation");
  const proofInput = document.querySelector("#paymentProof");
  const proofPreview = document.querySelector("#paymentProofPreview");
  const maxProofBytes = 5 * 1024 * 1024;
  const allowedProofTypes = new Set(["image/jpeg", "image/png", "image/webp"]);
  let proofObjectUrl = null;
  let qrGeneration = 0;
  let qrObjectUrl = null;
  let proofError = "";
  const getPaymentReference = (paymentState) => {
    const reservationKey = [paymentState.idMascota, paymentState.idServicio, paymentState.idVeterinario,
      paymentState.date, paymentState.time, paymentState.servicePrice].join("|");
    if (paymentState.paymentReference && paymentState.paymentReferenceFor === reservationKey) {
      return paymentState.paymentReference;
    }
    const randomPart = typeof window.crypto?.randomUUID === "function"
      ? window.crypto.randomUUID().replaceAll("-", "").toUpperCase()
      : `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 10)}`.toUpperCase();
    const reference = `VV-REF-${randomPart}`;
    state = saveBookingState({ paymentReference: reference, paymentReferenceFor: reservationKey });
    return reference;
  };
  const renderPaymentQr = (paymentState, method) => {
    if (!paymentQrCanvas) return;
    const generation = ++qrGeneration;
    const methodLabel = method.toUpperCase();
    const amount = Number(paymentState.servicePrice);
    const context = paymentQrCanvas.getContext("2d");
    if (context) {
      context.clearRect(0, 0, paymentQrCanvas.width, paymentQrCanvas.height);
      context.fillStyle = "#ffffff";
      context.fillRect(0, 0, paymentQrCanvas.width, paymentQrCanvas.height);
    }
    if (!Number.isFinite(amount) || amount < 0) {
      if (paymentQrCaption) paymentQrCaption.textContent = "No se puede generar el QR hasta que el importe de la reserva esté disponible.";
      return;
    }
    const reference = getPaymentReference(paymentState);
    const amountText = amount.toFixed(2);
    const qrText = `VITAVET | REFERENCIA DE PAGO | METODO=${methodLabel} | IMPORTE=PEN ${amountText} | REFERENCIA=${reference} | CODIGO INFORMATIVO`;
    if (paymentReference) paymentReference.textContent = reference;
    if (qrObjectUrl) URL.revokeObjectURL(qrObjectUrl);
    qrObjectUrl = null;
    if (paymentQrImage) paymentQrImage.hidden = true;
    paymentQrCanvas.hidden = false;
    if (paymentQrCaption) paymentQrCaption.textContent = "QR informativo: no procesa pagos.";
    paymentQrCanvas.setAttribute("aria-label", `Código informativo de ${methodLabel}`);
    if (!window.QRCode?.toCanvas) {
      if (paymentQrCaption) paymentQrCaption.textContent = "No se pudo generar el código informativo. Recarga la página para intentarlo de nuevo.";
      return;
    }
    window.QRCode.toCanvas(paymentQrCanvas, qrText, {
      width: 320,
      margin: 4,
      errorCorrectionLevel: "Q",
      color: { dark: "#173b32", light: "#ffffff" }
    }, (error) => {
      if (generation !== qrGeneration || !error) return;
      if (paymentQrCaption) paymentQrCaption.textContent = "No se pudo generar el código informativo. Recarga la página para intentarlo de nuevo.";
    });
    const token = sessionStorage.getItem("vitaVetToken");
    if (!token || !paymentQrImage) return;
    fetch(`${bookingApiBase}/pagos/qr/${encodeURIComponent(method)}`, {
      headers: { Authorization: `Bearer ${token}` }, cache: "no-store"
    }).then(async (response) => {
      if (!response.ok || generation !== qrGeneration) return;
      const image = await response.blob();
      if (!generation || generation !== qrGeneration || !["image/jpeg", "image/png"].includes(image.type)) return;
      qrObjectUrl = URL.createObjectURL(image);
      paymentQrImage.src = qrObjectUrl;
      paymentQrImage.alt = `Código QR configurado para ${methodLabel}`;
      paymentQrImage.hidden = false;
      paymentQrCanvas.hidden = true;
      if (paymentQrCaption) paymentQrCaption.textContent = `QR de ${methodLabel}. Verifica el importe y destinatario en tu aplicación.`;
      if (paymentInstructions) paymentInstructions.textContent = `Escanea el QR de ${methodLabel} y verifica el importe y destinatario en tu aplicación.`;
    }).catch(() => { /* El código informativo local permanece disponible. */ });
  };
  const syncPaymentInterface = (paymentState) => {
    const payingOnline = paymentState.paymentType !== "clinic";
    const method = normalizePaymentMethod(paymentState.paymentMethod) || "yape";
    if (confirmBookingButton) {
      confirmBookingButton.textContent = !payingOnline
        ? "Registrar cita y pago pendiente"
        : "Registrar cita y pago pendiente de verificación";
    }
    if (onlinePaymentSection) onlinePaymentSection.hidden = !payingOnline;
    if (clinicPaymentMessage) clinicPaymentMessage.hidden = payingOnline;
    const amount = Number(paymentState.servicePrice);
    if (paymentAmount) paymentAmount.textContent = Number.isFinite(amount) ? `S/ ${amount.toFixed(2)}` : "—";
    const wallet = method === "yape" || method === "plin";
    if (paymentQrFigure) paymentQrFigure.hidden = !payingOnline || !wallet;
    if (transferPaymentFields) transferPaymentFields.hidden = !payingOnline || !wallet;
    if (cardPaymentFields) cardPaymentFields.hidden = !payingOnline || method !== "tarjeta";
    if (payingOnline && method === "tarjeta") {
      if (paymentInstructions) paymentInstructions.textContent = "La solicitud quedará pendiente. No se procesará un cargo mientras VitaVet no cuente con una pasarela de pago.";
      if (qrGeneration) qrGeneration += 1;
      [cardNumberInput, cardHolderInput, cardExpiryInput, cardCvvInput].forEach(clearFieldError);
    } else if (payingOnline) {
      const methodLabel = method === "plin" ? "Plin" : "Yape";
      if (paymentInstructions) paymentInstructions.textContent = `Escanea el QR de ${methodLabel} y verifica el importe y destinatario en tu aplicación.`;
      renderPaymentQr(paymentState, method);
    }
    paymentMethodButtons.forEach((button) => {
      const selected = button.dataset.paymentMethod === method;
      button.classList.toggle("btn-outline", selected);
      button.classList.toggle("btn-secondary", !selected);
      button.setAttribute("aria-pressed", String(selected));
    });
    updateBookingSummaries(paymentState);
  };

  paymentMethodButtons.forEach((button) => {
    button.addEventListener("click", () => {
      state = saveBookingState({ paymentMethod: button.dataset.paymentMethod });
      if (button.dataset.paymentMethod !== "tarjeta") {
        [cardNumberInput, cardHolderInput, cardExpiryInput, cardCvvInput].forEach((input) => {
          if (input) input.value = "";
        });
      }
      syncPaymentInterface(state);
    });
  });
  document.querySelectorAll('input[name="paymentType"]').forEach((input) => {
    input.addEventListener("change", () => {
      const updates = { paymentType: input.value };
      if (input.value === "clinic") {
        updates.paymentMethod = "";
        [cardNumberInput, cardHolderInput, cardExpiryInput, cardCvvInput].forEach((field) => {
          if (field) field.value = "";
        });
      }
      else if (!normalizePaymentMethod(state.paymentMethod)) {
        updates.paymentMethod = paymentMethodButtons[0]?.dataset.paymentMethod || "";
      }
      state = saveBookingState(updates);
      syncPaymentInterface(state);
    });
  });

  const showFieldError = (input, message) => {
    if (!input) return false;
    const error = document.getElementById(`${input.id}-error`);
    input.setAttribute("aria-invalid", "true");
    if (error) { error.textContent = message; error.hidden = false; }
    return true;
  };
  const clearFieldError = (input) => {
    if (!input) return;
    input.removeAttribute("aria-invalid");
    const error = document.getElementById(`${input.id}-error`);
    if (error) { error.textContent = ""; error.hidden = true; }
  };
  [operationInput, proofInput].filter(Boolean).forEach((input) => {
    input.addEventListener("input", () => clearFieldError(input));
    input.addEventListener("change", () => clearFieldError(input));
  });

  const showProofError = (message) => {
    proofError = message || "";
    if (!proofInput) return;
    if (message) showFieldError(proofInput, message);
    else clearFieldError(proofInput);
  };
  proofInput?.addEventListener("change", () => {
    if (proofObjectUrl) URL.revokeObjectURL(proofObjectUrl);
    proofObjectUrl = null;
    const file = proofInput.files?.[0] || null;
    showProofError("");
    if (proofPreview) { proofPreview.hidden = true; proofPreview.removeAttribute("src"); }
    if (!file) return;
    const extension = file.name.split(".").pop()?.toLowerCase();
    if (!allowedProofTypes.has(file.type) || !["jpg", "jpeg", "png", "webp"].includes(extension)
        || file.size > maxProofBytes) {
      const tooLarge = file.size > maxProofBytes;
      proofInput.value = "";
      showProofError(tooLarge ? "El comprobante no debe superar 5 MB." : "Selecciona una imagen JPG, JPEG, PNG o WEBP.");
      return;
    }
    proofObjectUrl = URL.createObjectURL(file);
    if (proofPreview) { proofPreview.src = proofObjectUrl; proofPreview.hidden = false; }
  });

  const prepareProof = async (file) => {
    if (file.type !== "image/webp") return file;
    const bitmap = await createImageBitmap(file);
    try {
      if (bitmap.width > 4096 || bitmap.height > 4096 || bitmap.width * bitmap.height > 12_000_000) {
        throw new Error("El comprobante excede las dimensiones permitidas.");
      }
      const canvas = document.createElement("canvas");
      canvas.width = bitmap.width;
      canvas.height = bitmap.height;
      const context = canvas.getContext("2d");
      if (!context) throw new Error("No se pudo preparar el comprobante WEBP.");
      context.drawImage(bitmap, 0, 0);
      const png = await new Promise((resolve) => canvas.toBlob(resolve, "image/png"));
      if (!png) throw new Error("No se pudo convertir el comprobante WEBP.");
      return new File([png], file.name.replace(/\.webp$/i, ".png"), { type: "image/png" });
    } finally { bitmap.close?.(); }
  };

  // Card values are validated and discarded in-browser; only the method reaches VitaVet.
  confirmBookingButton?.addEventListener("click", (event) => {
    if (!paymentResumeReady) { event.preventDefault(); return; }
    const currentPayment = readBookingState();
    if (currentPayment.paymentType === "clinic") return;
    const selectedMethod = normalizePaymentMethod(currentPayment.paymentMethod) || "yape";
    if (selectedMethod === "tarjeta") {
      const errors = window.VitaVetCardValidation?.validate({
        number: cardNumberInput?.value,
        holder: cardHolderInput?.value,
        expiry: cardExpiryInput?.value,
        cvv: cardCvvInput?.value
      }) || [{ field: "cardNumber", message: "No se pudo validar los datos de la tarjeta." }];
      if (errors.length) {
        event.preventDefault();
        errors.forEach(({ field, message }) => showFieldError(document.getElementById(field), message));
        document.getElementById(errors[0].field)?.focus();
        return;
      }
      [cardNumberInput, cardHolderInput, cardExpiryInput, cardCvvInput].forEach((input) => {
        if (input) input.value = "";
      });
      return;
    }
    const errors = [];
    const operation = operationInput?.value.trim() || "";
    const file = proofInput?.files?.[0];
    if (!operation) errors.push([operationInput, "Ingresa el número de operación."]);
    else if (operation.length > 80) errors.push([operationInput, "El número de operación no debe superar 80 caracteres."]);
    if (proofError) errors.push([proofInput, proofError]);
    else if (!file) errors.push([proofInput, "Adjunta la imagen del comprobante."]);
    else if (file.size > maxProofBytes || !allowedProofTypes.has(file.type)) {
      errors.push([proofInput, "El comprobante debe ser JPG, JPEG, PNG o WEBP y no superar 5 MB."]);
    }
    if (errors.length) {
      event.preventDefault();
      errors.forEach(([input, message]) => showFieldError(input, message));
      errors[0][0]?.focus();
    }
  });

  let creatingAppointment = false;
  confirmBookingButton?.addEventListener("click", async (event) => {
    if (!paymentResumeReady) { event.preventDefault(); return; }
    if (event.defaultPrevented) return;
    event.preventDefault();
    if (creatingAppointment) return;

    const createMessage = document.querySelector("#bookingCreateMessage");
    const showTimeConflict = (message) => {
      setBookingMessage(createMessage, `${message} `);
      const link = document.createElement("a");
      link.href = "registro-fecha-hora.html";
      link.textContent = "Volver a elegir la fecha y hora";
      createMessage?.append(link);
    };
    const currentBooking = readBookingState();
    const missingStep = getMissingBookingStep(currentBooking);
    if (missingStep) {
      setBookingMessage(createMessage, `Completa primero ${missingStep.label}.`);
      return;
    }
    const token = sessionStorage.getItem("vitaVetToken");
    if (!token) {
      setBookingMessage(createMessage, "Tu sesión no es válida.", true);
      return;
    }

    const fecha = toApiBookingDate(currentBooking.date);
    const hora = toApiBookingTime(currentBooking.time);
    if (!fecha || !hora) {
      setBookingMessage(createMessage, "La fecha o la hora seleccionada no es válida.");
      return;
    }

    creatingAppointment = true;
    confirmBookingButton.setAttribute("aria-disabled", "true");
    const selectedPaymentMethod = normalizePaymentMethod(currentBooking.paymentMethod) || "yape";
    const clinicPayment = currentBooking.paymentType === "clinic";
    const cardRequest = !clinicPayment && selectedPaymentMethod === "tarjeta";
    confirmBookingButton.textContent = clinicPayment ? "Registrando reserva..."
      : cardRequest ? "Registrando solicitud..." : "Registrando cita y pago...";
    setBookingMessage(createMessage, clinicPayment
      ? "Registrando la cita programada y el pago pendiente para recepción..."
      : cardRequest ? "Registrando la cita programada y la solicitud de pago pendiente..."
        : "Registrando la cita programada y el pago para verificación...");
    let appointment = null;
    try {
      const services = await requestBookingApi(token, "/servicios");
      const service = Array.isArray(services)
        ? services.find((item) => Number(item.idServicio) === Number(currentBooking.idServicio))
        : null;
      let servicePrice = Number(service?.precio);
      if (!service || !Number.isFinite(servicePrice) || servicePrice < 0) {
        setBookingMessage(createMessage, "No se pudo verificar el precio actual del servicio. Inténtalo nuevamente.");
        return;
      }

      const savedBooking = readBookingState();
      const previousId = Number(savedBooking.createdAppointment?.idCita);
      if (Number.isInteger(previousId) && previousId > 0) {
        // Tras una recarga, valida con la API la cita devuelta por el POST anterior.
        appointment = await requestBookingApi(token, `/citas/${encodeURIComponent(previousId)}`);
      } else {
        const freshParams = new URLSearchParams({
          idVeterinario: String(currentBooking.idVeterinario), fecha,
          idServicio: String(currentBooking.idServicio)
        });
        const freshAvailability = await requestBookingApi(token, `/citas/disponibilidad?${freshParams}`);
        const chosenSlot = Array.isArray(freshAvailability)
          ? freshAvailability.find((slot) => formatApiTime(slot.hora, "") === currentBooking.time)
          : null;
        if (!chosenSlot?.disponible) {
          saveBookingState({ time: undefined, hora: undefined, timeAvailable: false });
          await refreshBookingAvailability({ preserveMessage: true });
          showTimeConflict("Ese horario ya no está disponible. Selecciona otro.");
          return;
        }
        appointment = await requestBookingApi(token, "/citas", {
          method: "POST",
          body: JSON.stringify({
            idMascota: Number(currentBooking.idMascota),
            idServicio: Number(currentBooking.idServicio),
            idVeterinario: Number(currentBooking.idVeterinario),
            fecha,
            hora
          })
        });
      }
      if (!appointment || !isValidBackendId(appointment.idCita)) {
        throw new Error("El servidor no devolvió una cita válida.");
      }
      if (Number(appointment.idMascota) !== Number(currentBooking.idMascota)
        || Number(appointment.idServicio) !== Number(currentBooking.idServicio)
        || Number(appointment.idVeterinario) !== Number(currentBooking.idVeterinario)) {
        throw new Error("La cita recuperada no coincide con las selecciones actuales.");
      }

      let bookingWithAppointment = saveBookingState({
        createdAppointment: appointment,
        idCita: Number(appointment.idCita),
        servicePrice,
        price: `S/ ${servicePrice.toFixed(2)}`,
        paymentError: undefined
      });
      const findExistingPayment = async () => {
        const payments = await requestBookingApi(token, "/pagos");
        if (!Array.isArray(payments)) throw new Error("Respuesta de pagos no válida.");
        return payments.find((payment) => Number(payment.idCita) === Number(appointment.idCita)) || null;
      };

      // También se consulta al reanudar tras recarga para no crear pagos duplicados.
      let payment = await findExistingPayment();
      const normalizedExistingState = String(payment?.estado || "").trim().toUpperCase();
      const unconfiguredPending = normalizedExistingState === "PENDIENTE"
        && (!payment?.modalidad || String(payment.modalidad).toLowerCase() === "online")
        && !payment?.metodo && !payment?.numeroOperacion && !payment?.comprobanteRef;
      const rejectedWallet = normalizedExistingState === "RECHAZADO"
        && ["yape", "plin"].includes(String(payment?.metodo || "").toLowerCase());
      if (payment && Number.isFinite(Number(payment.monto))) {
        servicePrice = Number(payment.monto);
        bookingWithAppointment = saveBookingState({ servicePrice, price: `S/ ${servicePrice.toFixed(2)}` });
      }
      if (!payment || unconfiguredPending || rejectedWallet) {
        const paymentType = normalizePaymentMode(bookingWithAppointment.paymentType);
        const paymentMethod = paymentType === "clinic" ? "efectivo"
          : normalizePaymentMethod(bookingWithAppointment.paymentMethod) || "yape";
        const cardPayment = paymentType !== "clinic" && paymentMethod === "tarjeta";
        const paymentForm = new FormData();
        paymentForm.append("idCita", String(appointment.idCita));
        paymentForm.append("modalidad", paymentType === "clinic" ? "presencial" : "online");
        paymentForm.append("metodo", paymentMethod);
        paymentForm.append("numeroOperacion", paymentType === "clinic" || cardPayment ? "" : (operationInput?.value.trim() || ""));
        if (paymentType !== "clinic" && !cardPayment) {
          const originalProof = proofInput?.files?.[0];
          if (!originalProof) throw new Error("Adjunta el comprobante de pago.");
          paymentForm.append("comprobante", await prepareProof(originalProof));
        }
        try {
          payment = await requestBookingMultipart(token, "/pagos/registrar", paymentForm);
        } catch (paymentError) {
          // Una respuesta perdida puede ocultar un guardado exitoso; reconcilia antes de reintentar.
          if ([400, 401, 403, 404, 409].includes(paymentError.status)) throw paymentError;
          try { payment = await findExistingPayment(); } catch { /* Mantiene el error original. */ }
          if (!payment) throw paymentError;
        }
        if (!payment || !isValidBackendId(payment.idPago)
          || Number(payment.idCita) !== Number(appointment.idCita)) {
          payment = await findExistingPayment();
        }
      }
      if (!payment || !isValidBackendId(payment.idPago)
        || Number(payment.idCita) !== Number(appointment.idCita)) {
        throw new Error("El servidor no confirmó el registro del pago.");
      }
      saveBookingState({ createdAppointment: appointment, createdPayment: payment, paymentError: undefined });
      window.location.href = "registro-confirmacion.html";
    } catch (error) {
      const errors = {
        400: "Los datos enviados no son válidos.",
        401: "Tu sesión ya no es válida.",
        403: "No tienes permisos para realizar esta operación.",
        404: "No se encontró la cita o alguno de los datos seleccionados.",
        409: error.message && !error.message.startsWith("HTTP ") ? error.message
          : "Ese horario acaba de ocuparse. Elige otro horario disponible.",
        500: "Ocurrió un error en el servidor. Inténtalo más tarde."
      };
      const errorMessage = errors[error.status]
        || (error instanceof TypeError ? "No se pudo conectar con el servidor. Inténtalo nuevamente." : error.message);
      if (appointment && isValidBackendId(appointment.idCita)) {
        saveBookingState({
          createdAppointment: appointment,
          idCita: Number(appointment.idCita),
          createdPayment: null,
          paymentError: errorMessage
        });
        setBookingMessage(createMessage,
          `La cita #${appointment.idCita} fue creada, pero no se pudo confirmar el registro del pago. ${errorMessage} Puedes volver a intentarlo; se verificará primero si el pago ya existe.`,
          error.status === 401);
      } else {
        if (error.status === 409) {
          saveBookingState({ time: undefined, hora: undefined, timeAvailable: false });
          await refreshBookingAvailability({ preserveMessage: true });
        }
        if (error.status === 409) showTimeConflict(errorMessage);
        else setBookingMessage(createMessage, errorMessage, error.status === 401);
      }
    } finally {
      creatingAppointment = false;
      confirmBookingButton.removeAttribute("aria-disabled");
      syncPaymentInterface(readBookingState());
    }
  });
  if (paymentMethodButtons.length || onlinePaymentSection) syncPaymentInterface(state);

  updateBookingSummaries(state);

  const resumePaymentForAppointment = async () => {
    if (!paymentResumeId) return;
    const button = confirmBookingButton;
    if (button) button.setAttribute("aria-disabled", "true");
    setBookingMessage(document.querySelector("#bookingCreateMessage"), "Cargando la cita y el pago pendiente…");
    try {
      if (!isValidBackendId(paymentResumeId)) throw new Error("La cita indicada no es válida.");
      const token = sessionStorage.getItem("vitaVetToken");
      if (!token) throw new Error("Tu sesión no es válida.");
      const [appointment, payments, pets, services, veterinarians] = await Promise.all([
        requestBookingApi(token, `/citas/${encodeURIComponent(paymentResumeId)}`),
        requestBookingApi(token, "/pagos"),
        requestBookingApi(token, "/mascotas"),
        requestBookingApi(token, "/servicios"),
        requestBookingApi(token, "/veterinarios")
      ]);
      const payment = Array.isArray(payments)
        ? payments.find((item) => Number(item.idCita) === Number(paymentResumeId)) : null;
      if (!appointment || Number(appointment.idCita) !== Number(paymentResumeId)
          || !Array.isArray(pets) || !Array.isArray(services) || !Array.isArray(veterinarians)
          || !payment || Number(payment.idCita) !== Number(paymentResumeId)) {
        throw new Error("No se encontró el pago pendiente asociado a esta cita.");
      }
      if (String(appointment.estado || "").trim().toUpperCase() !== "PROGRAMADA") {
        throw new Error("Solo puedes continuar el pago de una cita programada.");
      }
      const paymentState = String(payment.estado || "").trim().toUpperCase();
      const unconfiguredPending = paymentState === "PENDIENTE"
        && (!payment.modalidad || String(payment.modalidad).toLowerCase() === "online")
        && !payment.metodo && !payment.numeroOperacion && !payment.comprobanteRef;
      const rejectedWallet = paymentState === "RECHAZADO"
        && ["yape", "plin"].includes(String(payment.metodo || "").toLowerCase());
      if (!unconfiguredPending && !rejectedWallet) {
        throw new Error("Este pago no necesita continuar el registro desde esta pantalla.");
      }
      const pet = pets.find((item) => Number(item.idMascota) === Number(appointment.idMascota));
      const service = services.find((item) => Number(item.idServicio) === Number(appointment.idServicio));
      const veterinarian = veterinarians.find((item) => Number(item.idVeterinario) === Number(appointment.idVeterinario));
      const amount = Number(payment.monto);
      if (!pet || !service || !veterinarian || !Number.isFinite(amount) || amount < 0) {
        throw new Error("No se pudieron validar la mascota, el servicio o el importe de la cita.");
      }
      const date = formatApiDate(appointment.fecha, "");
      const time = formatApiTime(appointment.hora, "");
      if (!date || !time) throw new Error("La cita no tiene una fecha y hora válidas.");
      const petAge = pet.edad != null ? formatBookingPetAge(pet.edad, pet.edadMeses) : "";
      const petDescription = [pet.tipo, pet.raza, petAge].filter(Boolean).join(" · ") || "Mascota";
      const veterinarianName = [veterinarian.nombre, veterinarian.apellido].filter(Boolean).join(" ")
        || "Veterinario";
      state = saveBookingState({
        idMascota: Number(pet.idMascota), petName: pet.nombre, petDescription,
        petImage: String(pet.tipo || "").toLowerCase().includes("gato") ? "nala.jpg" : "milo.jpg",
        petPhotoUrl: pet.fotoUrl || "", idServicio: Number(service.idServicio),
        service: service.nombre, serviceDescription: service.descripcion || "",
        servicePrice: amount, price: `S/ ${amount.toFixed(2)}`,
        idVeterinario: Number(veterinarian.idVeterinario), veterinarian: veterinarianName,
        veterinarianSpecialty: veterinarian.especialidad || "Atención veterinaria",
        date, time, timeAvailable: true, paymentType: "now",
        paymentMethod: rejectedWallet ? String(payment.metodo).toLowerCase() : "yape",
        idCita: Number(appointment.idCita), createdAppointment: appointment,
        createdPayment: null, paymentError: undefined
      });
      restoreRadio("paymentType", "now");
      syncPaymentInterface(state);
      updateBookingSummaries(state);
      if (operationInput) operationInput.value = "";
      if (proofInput) proofInput.value = "";
      const backLink = document.querySelector('a[href="registro-fecha-hora.html"]');
      if (backLink) backLink.href = "pagos.html";
      paymentResumeReady = true;
      if (button) button.removeAttribute("aria-disabled");
      setBookingMessage(document.querySelector("#bookingCreateMessage"), "Selecciona Yape o Plin para continuar con el pago pendiente.");
    } catch (error) {
      setBookingMessage(document.querySelector("#bookingCreateMessage"), error.message || "No se pudo cargar el pago pendiente.");
    }
  };
  Promise.resolve().then(resumePaymentForAppointment);
};

const setBookingMessage = (element, text, loginLink = false) => {
  if (!element) return;
  element.replaceChildren(document.createTextNode(text));
  if (loginLink) {
    element.append(" ");
    const link = document.createElement("a");
    link.href = "login.html";
    link.textContent = "Iniciar sesión";
    element.append(link);
  }
  element.hidden = false;
};

const petPresentation = (pet) => {
  const type = String(pet.tipo || "");
  const isCat = type.toLocaleLowerCase("es").includes("gato");
  const image = isCat ? "nala.jpg" : "milo.jpg";
  const description = [type, pet.raza, Number.isFinite(Number(pet.edad)) ? formatBookingPetAge(pet.edad, pet.edadMeses) : ""]
    .filter(Boolean).join(" · ");
  return { image, photoUrl: pet.fotoUrl || "", description };
};

const attachRealSelection = (input, payload) => {
  input.addEventListener("change", () => {
    document.querySelectorAll(`input[name="${input.name}"]`).forEach((option) => {
      option.closest(".booking-option")?.classList.toggle("is-selected", option.checked);
    });
    const current = readBookingState();
    const selectionKey = input.name === "service" ? "idServicio" : input.name === "veterinarian" ? "idVeterinario" : null;
    const selectionChanged = selectionKey && Number(current[selectionKey]) !== Number(input.value);
    const reset = selectionChanged && input.name === "service" ? {
      idVeterinario: undefined, veterinarian: undefined, veterinarianSpecialty: undefined,
      date: undefined, fecha: undefined, time: undefined, hora: undefined, timeAvailable: false
    } : selectionChanged && input.name === "veterinarian" ? {
      date: undefined, fecha: undefined, time: undefined, hora: undefined, timeAvailable: false
    } : {};
    const next = saveBookingState({ ...reset, ...payload, createdAppointment: null, createdPayment: null, idCita: undefined });
    updateBookingSummaries(next);
    if (selectionChanged) window.dispatchEvent(new Event("vitaVetBookingChanged"));
  });
};

const renderPetOptions = (pets) => {
  const grid = document.querySelector("#petOptions");
  if (!grid) return;
  const previous = readBookingState();
  grid.replaceChildren();
  pets.forEach((pet) => {
    const id = Number(pet.idMascota);
    if (!Number.isInteger(id) || id <= 0 || typeof pet.nombre !== "string") return;
    const presentation = petPresentation(pet);
    const label = document.createElement("label");
    label.className = "booking-option booking-pet-option";
    const input = document.createElement("input");
    input.type = "radio";
    input.name = "pet";
    input.value = String(id);
    const image = document.createElement("img");
    image.className = "booking-pet-image";
    image.alt = `${pet.nombre}, ${presentation.description}`;
    if (window.VitaVetPetPhotos) {
      window.VitaVetPetPhotos.setImage(image, presentation.photoUrl,
        `../assets/images/mascotas/${presentation.image}`, image.alt);
    } else {
      image.src = `../assets/images/mascotas/${presentation.image}`;
    }
    const info = document.createElement("span");
    const name = document.createElement("span");
    name.className = "booking-pet-name";
    name.textContent = pet.nombre;
    const description = document.createElement("span");
    description.className = "booking-pet-details";
    description.textContent = presentation.description;
    info.append(name, description);
    label.append(input, image, info);
    grid.append(label);
    attachRealSelection(input, {
      idMascota: id,
      petId: id,
      pet: pet.nombre,
      petName: pet.nombre,
      petType: pet.tipo || "",
      petBreed: pet.raza || "",
      petSex: pet.sexo || "",
      petAge: pet.edad,
      petImage: presentation.image,
      petPhotoUrl: presentation.photoUrl,
      petDescription: presentation.description,
      createdAppointment: null,
      createdPayment: null,
      idCita: undefined
    });
  });
  const selected = grid.querySelector(`input[name="pet"][value="${previous.idMascota}"]`);
  if (selected) {
    selected.checked = true;
    selected.closest(".booking-option")?.classList.add("is-selected");
    selected.dispatchEvent(new Event("change", { bubbles: true }));
  } else if (previous.idMascota) {
    saveBookingState({ idMascota: undefined, petId: undefined, pet: undefined, petName: undefined,
      petType: undefined, petBreed: undefined, petSex: undefined, petAge: undefined,
      petImage: undefined, petPhotoUrl: undefined, petDescription: undefined,
      createdAppointment: null, createdPayment: null, idCita: undefined });
  }
  grid.hidden = grid.children.length === 0;
  updateBookingSummaries(readBookingState());
};

const renderServiceOptions = (services) => {
  const grid = document.querySelector("#serviceOptions");
  if (!grid) return;
  const previous = readBookingState();
  grid.replaceChildren();
  services.forEach((service) => {
    const id = Number(service.idServicio);
    const price = Number(service.precio);
    if (!Number.isInteger(id) || id <= 0 || typeof service.nombre !== "string" || !Number.isFinite(price)) return;
    const label = document.createElement("label");
    label.className = "booking-option";
    const input = document.createElement("input");
    input.type = "radio";
    input.name = "service";
    input.value = String(id);
    const header = document.createElement("span");
    header.className = "booking-option-header";
    const title = document.createElement("span");
    title.className = "booking-option-title";
    title.textContent = service.nombre;
    const priceLabel = document.createElement("span");
    priceLabel.className = "booking-option-price";
    priceLabel.textContent = `S/ ${price.toFixed(2)}`;
    header.append(title, priceLabel);
    const description = document.createElement("span");
    description.className = "booking-option-description";
    description.textContent = service.descripcion || "";
    label.append(input, header, description);
    grid.append(label);
    attachRealSelection(input, {
      idServicio: id,
      service: service.nombre,
      serviceDescription: service.descripcion || "",
      servicePrice: price,
      serviceDuration: service.duracionMinutos,
      price: `S/ ${price.toFixed(2)}`,
      createdAppointment: null,
      createdPayment: null,
      idCita: undefined
    });
  });
  const selected = grid.querySelector(`input[name="service"][value="${previous.idServicio}"]`);
  if (selected) {
    selected.checked = true;
    selected.closest(".booking-option")?.classList.add("is-selected");
    selected.dispatchEvent(new Event("change", { bubbles: true }));
  } else if (previous.idServicio) {
    saveBookingState({ idServicio: undefined, service: undefined, serviceDescription: undefined,
      servicePrice: undefined, serviceDuration: undefined, price: undefined, createdAppointment: null, createdPayment: null, idCita: undefined });
  }
  grid.hidden = grid.children.length === 0;
  updateBookingSummaries(readBookingState());
};

const renderVeterinarianOptions = (veterinarians) => {
  const grid = document.querySelector("#veterinarianOptions");
  if (!grid) return;
  const previous = readBookingState();
  const compatibleVeterinarians = window.VitaVetBookingCompatibility
    ?.compatibleVeterinarians(previous.service, veterinarians) || [];
  grid.replaceChildren();
  compatibleVeterinarians.forEach((veterinarian) => {
    const id = Number(veterinarian.idVeterinario);
    if (!Number.isInteger(id) || id <= 0 || typeof veterinarian.nombre !== "string"
      || typeof veterinarian.apellido !== "string") return;
    const fullName = `${veterinarian.nombre} ${veterinarian.apellido}`.trim();
    const label = document.createElement("label");
    label.className = "booking-option booking-veterinarian-option";
    const input = document.createElement("input");
    input.type = "radio";
    input.name = "veterinarian";
    input.value = String(id);
    const selection = document.createElement("span");
    selection.className = "booking-veterinarian-selection";
    selection.setAttribute("aria-hidden", "true");
    selection.textContent = "✓";
    const photo = document.createElement("img");
    photo.className = "booking-veterinarian-photo";
    if (veterinarian.fotoUrl) photo.src = veterinarian.fotoUrl;
    else photo.hidden = true;
    photo.alt = `Fotografía de ${fullName}`;
    photo.loading = "lazy";
    photo.addEventListener("error", () => { photo.hidden = true; });
    const info = document.createElement("span");
    info.className = "booking-veterinarian-info";
    const name = document.createElement("span");
    name.className = "booking-option-title";
    name.textContent = fullName;
    const specialty = document.createElement("span");
    specialty.className = "booking-option-description";
    specialty.textContent = veterinarian.especialidad || "";
    info.append(name, specialty);
    label.append(input, selection, photo, info);
    grid.append(label);
    attachRealSelection(input, {
      idVeterinario: id,
      veterinarian: fullName,
      veterinarianSpecialty: veterinarian.especialidad || "",
      createdAppointment: null,
      createdPayment: null,
      idCita: undefined
    });
  });
  const selected = grid.querySelector(`input[name="veterinarian"][value="${previous.idVeterinario}"]`);
  if (selected) {
    selected.checked = true;
    selected.closest(".booking-option")?.classList.add("is-selected");
    selected.dispatchEvent(new Event("change", { bubbles: true }));
  } else if (previous.idVeterinario) {
    saveBookingState({ idVeterinario: undefined, veterinarian: undefined,
      veterinarianSpecialty: undefined, date: undefined, fecha: undefined, time: undefined, hora: undefined,
      timeAvailable: false, createdAppointment: null, createdPayment: null, idCita: undefined });
  }
  grid.hidden = grid.children.length === 0;
  updateBookingSummaries(readBookingState());
};

const loadBookingCatalog = async (endpoint, gridSelector, messageSelector, render, emptyMessage, allowPetRegistration = false) => {
  const grid = document.querySelector(gridSelector);
  const message = document.querySelector(messageSelector);
  if (!grid || !message) return;
  const token = sessionStorage.getItem("vitaVetToken");
  if (!token) {
    setBookingMessage(message, "Tu sesión no es válida.", true);
    return;
  }
  try {
    const response = await fetch(`http://localhost:8080/api/${endpoint}`, {
      headers: { Authorization: `Bearer ${token}` }
    });
    if (!response.ok) {
      const errors = {
        401: "Tu sesión ya no es válida.",
        403: "No tienes permisos para consultar estos datos.",
        404: "No se encontraron los datos solicitados.",
        500: "Ocurrió un error en el servidor. Inténtalo más tarde."
      };
      setBookingMessage(message, errors[response.status] || "No se pudieron cargar los datos.", response.status === 401);
      return;
    }
    const data = await response.json();
    if (!Array.isArray(data)) {
      setBookingMessage(message, "El servidor devolvió una respuesta no válida.");
      return;
    }
    if (!data.length) {
      grid.replaceChildren();
      grid.hidden = true;
      if (allowPetRegistration) {
        message.replaceChildren(document.createTextNode(emptyMessage + " "));
        const link = document.createElement("a");
        link.href = "registro-mascota.html";
        link.textContent = "Registrar mascota";
        message.append(link);
        message.hidden = false;
      } else {
        setBookingMessage(message, emptyMessage);
      }
      return;
    }
    message.hidden = true;
    render(data);
    if (!grid.children.length) {
      grid.hidden = true;
      if (allowPetRegistration) {
        message.replaceChildren(document.createTextNode(emptyMessage + " "));
        const link = document.createElement("a");
        link.href = "registro-mascota.html";
        link.textContent = "Registrar mascota";
        message.append(link);
        message.hidden = false;
      } else {
        setBookingMessage(message, emptyMessage);
      }
      return;
    }
    message.hidden = false;
    message.textContent = "Selecciona una opción para continuar.";
  } catch {
    setBookingMessage(message, "No se pudo conectar con el servidor. Inténtalo nuevamente.");
  }
};

const bindBookingContinue = () => {
  const path = window.location.pathname;
  const rules = [
    ["/registro-cita.html", 'a[href="registro-servicio.html"]', (state) => isValidBackendId(state.idMascota)],
    ["/registro-servicio.html", 'a[href="registro-veterinario.html"]', (state) => isValidBackendId(state.idServicio)],
    ["/registro-veterinario.html", "#continueVeterinarian", (state) => isValidBackendId(state.idVeterinario)],
    ["/registro-fecha-hora.html", 'a[href="registro-pago.html"]', (state) => isValidBookingDate(state.date)
      && isValidBookingTime(state.time) && state.timeAvailable === true]
  ];
  const rule = rules.find(([page]) => path.endsWith(page));
  if (!rule) return;
  const [page, selector, isValid] = rule;
  const button = document.querySelector(selector);
  const messageSelector = page.includes("registro-cita") ? "#petCatalogMessage"
    : page.includes("registro-servicio") ? "#serviceCatalogMessage"
      : page.includes("registro-veterinario") ? "#veterinarianCatalogMessage" : null;
  button?.addEventListener("click", (event) => {
    if (isValid(readBookingState())) return;
    event.preventDefault();
    const message = messageSelector ? document.querySelector(messageSelector) : null;
    setBookingMessage(message, "Completa la selección antes de continuar.");
  });
};

const formatApiDate = (value, fallback) => {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value || "");
  if (!match) return fallback;
  return `${Number(match[3])} ${calendarMonthNames[Number(match[2]) - 1]} ${match[1]}`;
};

const formatApiTime = (value, fallback) => {
  const match = /^(\d{2}):(\d{2})/.exec(value || "");
  if (!match) return fallback;
  const hour24 = Number(match[1]);
  const suffix = hour24 >= 12 ? "PM" : "AM";
  const hour12 = hour24 % 12 || 12;
  return `${String(hour12).padStart(2, "0")}:${match[2]} ${suffix}`;
};

const renderCreatedConfirmation = async () => {
  if (!window.location.pathname.endsWith("/registro-confirmacion.html")) return;
  const state = readBookingState();
  const section = document.querySelector(".booking-confirmation");
  const message = document.querySelector("#bookingConfirmationMessage");
  if (!section || !message) return;

  const showFailure = (text, href, linkText) => {
    section.hidden = true;
    message.replaceChildren(document.createTextNode(`${text} `));
    const link = document.createElement("a");
    link.href = href;
    link.textContent = linkText;
    message.append(link);
    message.hidden = false;
  };
  const appointmentId = Number(state.createdAppointment?.idCita);
  const paymentId = Number(state.createdPayment?.idPago);
  if (!Number.isInteger(appointmentId) || appointmentId <= 0) {
    showFailure("No hay una cita registrada para confirmar.", "registro-cita.html", "Iniciar un registro de cita");
    return;
  }
  if (!Number.isInteger(paymentId) || paymentId <= 0) {
    showFailure(`La cita #${appointmentId} fue creada, pero el pago no está confirmado.`, "registro-pago.html", "Volver al registro del pago");
    return;
  }

  try {
    const token = sessionStorage.getItem("vitaVetToken");
    if (!token) {
      const error = new Error("Sesión inválida");
      error.status = 401;
      throw error;
    }
    const [appointment, payment, pets, services, veterinarians] = await Promise.all([
      requestBookingApi(token, `/citas/${encodeURIComponent(appointmentId)}`),
      requestBookingApi(token, `/pagos/${encodeURIComponent(paymentId)}`),
      requestBookingApi(token, "/mascotas"),
      requestBookingApi(token, "/servicios"),
      requestBookingApi(token, "/veterinarios")
    ]);
    if (!appointment || Number(appointment.idCita) !== appointmentId
      || !payment || Number(payment.idPago) !== paymentId
      || Number(payment.idCita) !== appointmentId) {
      throw new Error("La cita y el pago no coinciden.");
    }
    if (!Array.isArray(pets) || !Array.isArray(services) || !Array.isArray(veterinarians)) {
      throw new Error("No se pudieron verificar los catálogos de la cita.");
    }

    saveBookingState({ createdAppointment: appointment, createdPayment: payment });
    const pet = pets.find((item) => Number(item.idMascota) === Number(appointment.idMascota));
    const service = services.find((item) => Number(item.idServicio) === Number(appointment.idServicio));
    const veterinarian = veterinarians.find((item) => Number(item.idVeterinario) === Number(appointment.idVeterinario));
    const petName = pet?.nombre || "No disponible";
    const petDetails = pet
      ? [pet.tipo, pet.raza, pet.edad !== undefined && pet.edad !== null ? formatBookingPetAge(pet.edad, pet.edadMeses) : ""].filter(Boolean).join(" · ") || "Mascota"
      : "No disponible";
    const date = formatApiDate(appointment.fecha, "No disponible");
    const time = formatApiTime(appointment.hora, "No disponible");
    const amount = Number(payment.monto);
    const amountLabel = Number.isFinite(amount) ? `S/ ${amount.toFixed(2)}` : "No disponible";
    const vetName = veterinarian
      ? [veterinarian.nombre, veterinarian.apellido].filter(Boolean).join(" ") || "No disponible"
      : "No disponible";
    const modalityLabels = { online: "Pago en línea", presencial: "Pago presencial" };
    const methodLabels = { yape: "Yape", plin: "Plin", tarjeta: "Tarjeta", efectivo: "Efectivo" };
    const modality = modalityLabels[String(payment.modalidad || "").toLocaleLowerCase("es")] || "No disponible";
    const method = methodLabels[String(payment.metodo || "").toLocaleLowerCase("es")] || "No disponible";

    const title = document.querySelector("#confirmation-title");
    const confirmationText = section.querySelector(".booking-confirmation-text");
    const normalizedPaymentState = String(payment.estado || "").trim().toUpperCase();
    const isClinicReservation = String(payment.modalidad || "").toLowerCase() === "presencial"
      && String(payment.metodo || "").toLowerCase() === "efectivo"
      && ["PENDIENTE", "PENDIENTE_VERIFICACION"].includes(normalizedPaymentState);
    const paymentStateLabels = {
      PENDIENTE: "Pendiente",
      PENDIENTE_VERIFICACION: "Pendiente de verificación",
      VERIFICADO: "Verificado",
      PAGADO: "Pagado",
      RECHAZADO: "Rechazado"
    };
    const paymentStateLabel = String(payment.modalidad || "").toLowerCase() === "online"
      && payment.comprobanteRef && normalizedPaymentState === "PENDIENTE"
      ? "Pendiente de verificación"
      : paymentStateLabels[normalizedPaymentState] || payment.estado || "No disponible";
    if (title) title.textContent = isClinicReservation ? "Reserva confirmada" : "Cita registrada";
    const confirmationPdfTitle = document.querySelector(".booking-confirmation-pdf .section-title");
    const pdfButtonLabel = isClinicReservation ? "Descargar constancia de reserva" : "Descargar constancia de pago";
    if (confirmationPdfTitle) confirmationPdfTitle.textContent = isClinicReservation ? "Constancia de reserva" : "Constancia de pago";
    if (confirmationText) {
      confirmationText.textContent = isClinicReservation
        ? `La cita #${appointment.idCita} de ${petName} está ${appointment.estado || "PROGRAMADA"}. El pago se realizará en recepción y figura como pendiente.`
        : `La cita #${appointment.idCita} de ${petName} está ${appointment.estado || "PROGRAMADA"}. El pago #${payment.idPago} figura como: ${paymentStateLabel}${String(payment.metodo || "").toLowerCase() === "tarjeta" && normalizedPaymentState !== "VERIFICADO" ? "; no se procesó ningún cobro" : ""}.`;
    }
    const petImage = section.querySelector(".booking-summary-image");
    if (petImage) {
      petImage.hidden = !pet;
      if (pet) {
        petImage.alt = `${petName}, ${petDetails}`;
        const fallback = String(pet.tipo || "").toLocaleLowerCase("es").includes("gato")
          ? "../assets/images/mascotas/nala.jpg" : "../assets/images/mascotas/milo.jpg";
        if (window.VitaVetPetPhotos) {
          window.VitaVetPetPhotos.setImage(petImage, pet.fotoUrl, fallback, petImage.alt);
        } else {
          petImage.src = fallback;
        }
      }
    }
    const nameElement = section.querySelector(".booking-summary-pet-name");
    if (nameElement) nameElement.textContent = petName;
    const detailsElement = section.querySelector(".booking-summary-pet-details");
    if (detailsElement) detailsElement.textContent = petDetails;
    const appointmentStatus = section.querySelector(".booking-summary-pet .confirmed");
    if (appointmentStatus) {
      appointmentStatus.textContent = appointment.estado || "No disponible";
      const status = String(appointment.estado || "").trim().toLocaleUpperCase("es");
      appointmentStatus.className = status === "PROGRAMADA" ? "scheduled"
        : status === "COMPLETADA" ? "completed"
          : status === "CANCELADA" ? "cancelled" : "confirmed";
    }

    const normalizeLabel = (text) => text.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLocaleLowerCase("es").trim();
    const ensureConfirmationRow = (label) => {
      const rows = section.querySelectorAll(".booking-summary-row");
      const existing = Array.from(rows).find((row) => normalizeLabel(row.querySelector(".booking-summary-label")?.textContent) === normalizeLabel(label));
      if (existing) return existing;
      const row = document.createElement("div");
      row.className = "booking-summary-row";
      const labelElement = document.createElement("span");
      labelElement.className = "booking-summary-label";
      labelElement.textContent = label;
      const valueElement = document.createElement("span");
      valueElement.className = "booking-summary-value";
      row.append(labelElement, valueElement);
      section.querySelector(".booking-summary-list")?.append(row);
      return row;
    };
    ensureConfirmationRow("Estado de cita");
    ensureConfirmationRow("Número de operación");

    const values = {
      "id de cita": String(appointment.idCita),
      "estado de cita": appointment.estado || "No disponible",
      servicio: service?.nombre || "No disponible",
      veterinario: vetName,
      especialidad: veterinarian?.especialidad || "No disponible",
      "fecha y hora": `${date}, ${time}`,
      "monto registrado": amountLabel,
      "modalidad de pago": modality,
      "metodo de pago": method,
      "numero de operacion": payment.numeroOperacion || (isClinicReservation ? "No aplica (pago presencial)" : "No disponible"),
      "id de pago": String(payment.idPago),
      "estado del pago": payment.estado || "No disponible"
    };
    section.querySelectorAll(".booking-summary-row").forEach((row) => {
      const label = normalizeLabel(row.querySelector(".booking-summary-label")?.textContent || "");
      const value = row.querySelector(".booking-summary-value");
      row.hidden = false;
      row.style.display = "";
      if (value && Object.prototype.hasOwnProperty.call(values, label)) value.textContent = values[label];
    });

    const pdfDescription = document.querySelector("#confirmationPdfDescription");
    if (pdfDescription) {
      pdfDescription.textContent = isClinicReservation
        ? "La constancia confirma la reserva registrada. El pago queda pendiente para realizarse en recepción."
        : String(payment.metodo || "").toLowerCase() === "tarjeta" && normalizedPaymentState !== "VERIFICADO"
          ? "La constancia mostrará la solicitud pendiente; no se procesó un cobro con tarjeta."
          : `Descarga la constancia con el estado actual del pago: ${paymentStateLabel}.`;
    }
    const pdfButton = document.querySelector("#downloadPaymentPdfButton");
    const pdfMessage = document.querySelector("#confirmationPdfMessage");
    if (pdfButton) pdfButton.textContent = pdfButtonLabel;
    pdfButton?.addEventListener("click", async () => {
      if (pdfButton.disabled) return;
      pdfButton.disabled = true;
      pdfButton.textContent = "Generando PDF...";
      if (pdfMessage) { pdfMessage.hidden = true; pdfMessage.textContent = ""; }
      try {
        const response = await fetch(`${bookingApiBase}/pagos/${encodeURIComponent(payment.idPago)}/pdf`, {
          headers: { Authorization: `Bearer ${token}` }, cache: "no-store"
        });
        if (!response.ok) {
          const error = new Error(response.status === 404 ? "No se encontró el pago para generar el PDF."
            : response.status === 401 ? "Tu sesión expiró. Inicia sesión nuevamente."
              : response.status === 403 ? "No tienes permiso para descargar este documento."
                : "No se pudo generar el comprobante PDF.");
          error.status = response.status;
          throw error;
        }
        const blob = await response.blob();
        if (!blob.size || !blob.type.toLowerCase().includes("application/pdf")) {
          throw new Error("El servidor devolvió un documento vacío o no válido.");
        }
        const url = URL.createObjectURL(blob);
        const link = document.createElement("a");
        link.href = url;
        link.download = isClinicReservation
          ? `vitavet-reserva-${appointment.idCita}.pdf` : `vitavet-pago-${payment.idPago}.pdf`;
        link.click();
        window.setTimeout(() => URL.revokeObjectURL(url), 1000);
        if (pdfMessage) { pdfMessage.textContent = "El comprobante PDF se descargó correctamente."; pdfMessage.hidden = false; }
      } catch (error) {
        if (pdfMessage) { pdfMessage.textContent = error.message || "No se pudo descargar el comprobante PDF."; pdfMessage.hidden = false; }
      } finally {
        pdfButton.disabled = false;
        pdfButton.textContent = pdfButtonLabel;
      }
    });
    message.hidden = true;
    section.hidden = false;
  } catch (error) {
    const messages = {
      400: "La respuesta de confirmación no es válida.",
      401: "Tu sesión no es válida. Inicia sesión nuevamente.",
      403: "No tienes permiso para consultar esta cita o pago.",
      404: "No se encontró la cita o el pago registrado.",
      409: "La cita y el pago no coinciden.",
      500: "Ocurrió un error en el servidor al cargar la confirmación."
    };
    showFailure(messages[error.status] || "No se pudo verificar la confirmación con el servidor.", "citas.html", "Ver mis citas");
  }
};
syncBookingSelections();
bindBookingContinue();

if (window.location.pathname.endsWith("/registro-cita.html")) {
  loadBookingCatalog("mascotas", "#petOptions", "#petCatalogMessage", renderPetOptions,
    "No tienes mascotas registradas.", true);
} else if (window.location.pathname.endsWith("/registro-servicio.html")) {
  loadBookingCatalog("servicios", "#serviceOptions", "#serviceCatalogMessage", renderServiceOptions,
    "No hay servicios disponibles.");
} else if (window.location.pathname.endsWith("/registro-veterinario.html")) {
  loadBookingCatalog("veterinarios", "#veterinarianOptions", "#veterinarianCatalogMessage", renderVeterinarianOptions,
    "No hay veterinarios compatibles con el servicio seleccionado.");
}

renderCreatedConfirmation();
