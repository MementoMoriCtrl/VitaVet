(() => {
  if (new URLSearchParams(window.location.search).get("seccion") !== "citas") return;

  const token = window.VitaVetAuth?.getToken?.();
  if (!token) return;

  const tableBody = document.querySelector("#appointmentsTableBody");
  const feedback = document.querySelector("#appointmentsFeedback");
  const dialog = document.querySelector("#appointmentDialog");
  const form = document.querySelector("#appointmentForm");
  const title = document.querySelector("#appointmentDialogTitle");
  const statusField = document.querySelector("#appointmentStatusField");
  const newStatusNote = document.querySelector("#newAppointmentStatus");
  let appointments = [];
  let clients = [];
  let pets = [];
  let veterinarians = [];
  let services = [];
  let editingId = null;
  let availabilityRequest = 0;
  let savingAppointment = false;
  const availabilityMessage = document.querySelector("#appointmentAvailabilityMessage");

  const showFeedback = (message, isError = false) => {
    feedback.textContent = message;
    feedback.hidden = false;
    feedback.classList.toggle("is-error", isError);
  };

  const errorMessage = (status) => ({
    403: "No tienes permisos para realizar esta acción.",
    404: "Cita o registro relacionado no encontrado.",
    409: "No se pudo completar la operación por un conflicto o estado no permitido.",
    400: "Los datos ingresados no son válidos.",
    500: "Ocurrió un error del servidor. Inténtalo más tarde."
  }[status] || "No se pudo completar la operación.");

  const request = async (resource, options = {}) => {
    let response;
    try {
      response = await fetch(`http://localhost:8080/api/${resource}`, {
        ...options,
        headers: {
          Authorization: `Bearer ${token}`,
          ...(options.body ? { "Content-Type": "application/json" } : {}),
          ...options.headers
        }
      });
    } catch {
      throw new Error("No se pudo conectar con el servidor. Verifica que el backend esté activo.");
    }
    if (response.status === 401) {
      window.VitaVetAuth.logout();
      throw new Error("Sesión expirada. Inicia sesión nuevamente.");
    }
    if (!response.ok) {
      let message = errorMessage(response.status);
      try {
        const payload = await response.json();
        const backendMessage = [payload.message, payload.detail, payload.error]
          .find((value) => typeof value === "string"
            && value.trim()
            && value.length <= 240
            && !/(?:\n\s*at\s|org\.springframework|java\.lang|Exception:)/i.test(value));
        if (backendMessage) message = backendMessage;
      } catch { /* Algunas respuestas de error no incluyen JSON. */ }
      const error = new Error(message);
      error.status = response.status;
      throw error;
    }
    if (response.status === 204) return null;
    const contentType = response.headers.get("content-type") || "";
    return contentType.includes("application/json") ? response.json() : null;
  };

  const addCell = (row, value) => {
    const cell = document.createElement("td");
    cell.textContent = value == null || value === "" ? "No disponible" : String(value);
    row.append(cell);
  };

  const formatDate = (value) => {
    const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(value || ""));
    if (!match) return "No disponible";
    const date = new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]));
    return new Intl.DateTimeFormat("es-PE", { day: "2-digit", month: "short", year: "numeric" }).format(date);
  };

  const formatTime = (value) => {
    const match = /^(\d{2}):(\d{2})/.exec(String(value || ""));
    if (!match) return "No disponible";
    const hour = Number(match[1]);
    const minute = match[2];
    const suffix = hour >= 12 ? "PM" : "AM";
    return `${String(hour % 12 || 12).padStart(2, "0")}:${minute} ${suffix}`;
  };

  const normalizeStatus = (value) => String(value || "").trim().toUpperCase();
  const fullName = (person) => [person?.nombre, person?.apellido]
    .filter((part) => typeof part === "string" && part.trim()).join(" ").trim();

  const mapById = (collection, idKey) => new Map(collection.map((item) => [String(item[idKey]), item]));

  const renderAppointments = () => {
    if (!appointments.length) {
      tableBody.innerHTML = '<tr><td colspan="9" class="admin-table-message">No hay citas registradas.</td></tr>';
      return;
    }
    const petById = mapById(pets, "idMascota");
    const clientById = mapById(clients, "idUsuario");
    const veterinarianById = mapById(veterinarians, "idVeterinario");
    const serviceById = mapById(services, "idServicio");
    const rows = appointments.map((appointment) => {
      const row = document.createElement("tr");
      const pet = petById.get(String(appointment.idMascota));
      const client = pet ? clientById.get(String(pet.idUsuario)) : null;
      const veterinarian = veterinarianById.get(String(appointment.idVeterinario));
      const service = serviceById.get(String(appointment.idServicio));
      const veterinarianName = veterinarian
        ? [veterinarian.nombre, veterinarian.apellido].filter((part) => typeof part === "string" && part.trim()).join(" ")
        : "";
      [
        appointment.idCita,
        fullName(client) || "No disponible",
        pet?.nombre || "No disponible",
        veterinarianName || "No disponible",
        service?.nombre || "No disponible",
        formatDate(appointment.fecha),
        formatTime(appointment.hora),
        appointment.estado || "No disponible"
      ].forEach((value) => addCell(row, value));
      const actions = document.createElement("td");
      actions.className = "admin-user-actions";
      const editButton = document.createElement("button");
      editButton.type = "button";
      editButton.className = "admin-user-action";
      editButton.textContent = "Editar";
      editButton.disabled = normalizeStatus(appointment.estado) !== "PROGRAMADA";
      editButton.title = editButton.disabled ? "Solo las citas programadas se pueden editar." : "Editar cita";
      editButton.addEventListener("click", () => editAppointment(appointment.idCita));
      const cancelButton = document.createElement("button");
      cancelButton.type = "button";
      cancelButton.className = "admin-user-action is-danger";
      cancelButton.textContent = "Cancelar";
      cancelButton.disabled = normalizeStatus(appointment.estado) !== "PROGRAMADA";
      cancelButton.title = cancelButton.disabled ? "Solo las citas programadas se pueden cancelar." : "Cancelar cita";
      cancelButton.addEventListener("click", () => cancelAppointment(appointment));
      actions.append(editButton, cancelButton);
      row.append(actions);
      return row;
    });
    tableBody.replaceChildren(...rows);
  };

  const setOptions = (select, items, idKey, labelFor, placeholder) => {
    const options = [new Option(placeholder, "")];
    items.forEach((item) => options.push(new Option(labelFor(item), String(item[idKey]))));
    select.replaceChildren(...options);
  };

  const setAvailabilityMessage = (message) => {
    if (availabilityMessage) availabilityMessage.textContent = message;
  };

  const resetAvailability = (message) => {
    availabilityRequest += 1;
    const hourSelect = form.elements.hora;
    if (hourSelect) {
      setOptions(hourSelect, [], "hora", () => "", "Selecciona servicio, veterinario y fecha");
      hourSelect.disabled = true;
    }
    setAvailabilityMessage(message);
  };

  const updatePetOptions = (preferredPetId = null) => {
    const customerId = form.elements.idCliente.value;
    const selectedPetId = preferredPetId ?? form.elements.idMascota.value;
    const customer = clients.find((item) => String(item.idUsuario) === String(customerId));
    const customerPets = customerId ? pets.filter((pet) => String(pet.idUsuario) === String(customerId)) : [];
    setOptions(form.elements.idMascota, customerPets, "idMascota", (pet) => {
      const owner = fullName(customer) || "Cliente";
      const details = [pet.tipo, pet.raza].filter(Boolean).join(" · ");
      return `${pet.nombre || "Mascota sin nombre"} (${owner})${details ? ` · ${details}` : ""}`;
    }, customerId ? "Selecciona una mascota" : "Selecciona primero un cliente");
    form.elements.idMascota.disabled = !customerId || customerPets.length === 0;
    if (customerPets.some((pet) => String(pet.idMascota) === String(selectedPetId))) {
      form.elements.idMascota.value = String(selectedPetId);
    }
    if (customerId && customerPets.length === 0) setAvailabilityMessage("Este cliente no tiene mascotas registradas.");
    return customerPets;
  };

  const updateCompatibleVeterinarians = (preferredVeterinarianId = null) => {
    const selectedId = preferredVeterinarianId ?? form.elements.idVeterinario.value;
    const service = services.find((item) => String(item.idServicio) === String(form.elements.idServicio.value));
    const compatibility = window.VitaVetBookingCompatibility;
    const compatible = service && compatibility?.compatibleVeterinarians
      ? compatibility.compatibleVeterinarians(service.nombre, veterinarians) : [];
    setOptions(form.elements.idVeterinario, compatible, "idVeterinario", (vet) => {
      const name = fullName(vet) || "Veterinario sin nombre";
      return vet.especialidad ? `${name} · ${vet.especialidad}` : name;
    }, service ? "Selecciona un veterinario compatible" : "Selecciona primero un servicio");
    form.elements.idVeterinario.disabled = !service || compatible.length === 0;
    if (compatible.some((vet) => String(vet.idVeterinario) === String(selectedId))) {
      form.elements.idVeterinario.value = String(selectedId);
    }
    return compatible;
  };

  const refreshAvailability = async () => {
    const requestId = ++availabilityRequest;
    const veterinarianId = form.elements.idVeterinario.value;
    const serviceId = form.elements.idServicio.value;
    const date = form.elements.fecha.value;
    const hourSelect = form.elements.hora;
    const previousHour = hourSelect.value;
    if (!veterinarianId || !serviceId || !date) {
      resetAvailability("Selecciona servicio, veterinario y fecha para consultar horarios.");
      return;
    }
    hourSelect.replaceChildren(new Option("Consultando horarios...", ""));
    hourSelect.disabled = true;
    setAvailabilityMessage("Consultando disponibilidad actual...");
    const params = new URLSearchParams({ idVeterinario: veterinarianId, idServicio: serviceId, fecha: date });
    if (editingId) params.set("idCita", String(editingId));
    try {
      const slots = await request(`citas/disponibilidad?${params.toString()}`);
      if (requestId !== availabilityRequest) return;
      if (!Array.isArray(slots)) throw new Error("La respuesta de disponibilidad no es válida.");
      const options = [new Option("Selecciona una hora", "")];
      slots.forEach((slot) => {
        const value = String(slot.hora || "").slice(0, 5);
        if (!/^\d{2}:\d{2}$/.test(value)) return;
        const option = new Option(`${value} · ${slot.disponible ? "Disponible" : "Ocupado"}`, value);
        option.disabled = !slot.disponible;
        if (!slot.disponible) option.className = "admin-appointment-slot-occupied";
        options.push(option);
      });
      hourSelect.replaceChildren(...options);
      hourSelect.disabled = options.length === 1;
      const previousStillAvailable = slots.some((slot) => String(slot.hora || "").startsWith(previousHour)
        && slot.disponible);
      if (previousHour && previousStillAvailable) hourSelect.value = previousHour;
      const availableCount = slots.filter((slot) => slot.disponible).length;
      if (!slots.length) setAvailabilityMessage("No hay horarios posibles para esa fecha y combinación.");
      else if (!availableCount) setAvailabilityMessage("No hay horarios disponibles. Los ocupados aparecen deshabilitados.");
      else setAvailabilityMessage(`${availableCount} horario(s) disponible(s). Los ocupados aparecen deshabilitados.`);
    } catch (error) {
      if (requestId !== availabilityRequest) return;
      resetAvailability(error.message || "No se pudo consultar la disponibilidad.");
      showFeedback(error.message || "No se pudo consultar la disponibilidad.", true);
    }
  };

  const loadData = async () => {
    tableBody.innerHTML = '<tr><td colspan="9" class="admin-table-message">Cargando citas...</td></tr>';
    const results = await Promise.allSettled([
      request("citas"),
      request("mascotas"),
      request("veterinarios"),
      request("servicios"),
      request("usuarios")
    ]);
    const [appointmentsResult, petsResult, veterinariansResult, servicesResult, clientsResult] = results;
    if (appointmentsResult.status !== "fulfilled" || !Array.isArray(appointmentsResult.value)) {
      const error = appointmentsResult.status === "rejected"
        ? appointmentsResult.reason
        : new Error("La respuesta de citas no es válida.");
      tableBody.innerHTML = '<tr><td colspan="9" class="admin-table-message">No se pudieron cargar las citas.</td></tr>';
      showFeedback(error.message, true);
      return;
    }
    appointments = appointmentsResult.value;
    clients = clientsResult.status === "fulfilled" && Array.isArray(clientsResult.value)
      ? clientsResult.value.filter((client) => normalizeStatus(client.rol) === "CLIENTE") : [];
    pets = petsResult.status === "fulfilled" && Array.isArray(petsResult.value) ? petsResult.value : [];
    veterinarians = veterinariansResult.status === "fulfilled" && Array.isArray(veterinariansResult.value)
      ? veterinariansResult.value : [];
    services = servicesResult.status === "fulfilled" && Array.isArray(servicesResult.value) ? servicesResult.value : [];
    const counter = document.querySelector("#countCitas");
    if (counter) counter.textContent = String(appointments.length);
    setOptions(form.elements.idCliente, clients, "idUsuario", (client) => {
      const name = fullName(client) || "Cliente sin nombre";
      return client.correo ? `${name} · ${client.correo}` : name;
    }, "Selecciona un cliente");
    setOptions(form.elements.idServicio, services, "idServicio", (service) => service.nombre || "No disponible", "Selecciona un servicio");
    updatePetOptions();
    updateCompatibleVeterinarians();
    resetAvailability("Selecciona servicio, veterinario y fecha para consultar horarios.");
    renderAppointments();
    const catalogErrors = [petsResult, veterinariansResult, servicesResult, clientsResult]
      .filter((result) => result.status === "rejected");
    if (catalogErrors.length) showFeedback("No se pudieron cargar todos los catálogos; algunas relaciones pueden mostrarse como No disponible.", true);
  };

  const statusOptions = (currentStatus = null) => {
    const knownStates = ["Programada", "Completada", "Cancelada"];
    form.elements.estado.replaceChildren(...knownStates.map((state) => new Option(state, state)));
    const normalized = normalizeStatus(currentStatus);
    const canonical = knownStates.find((state) => normalizeStatus(state) === normalized);
    if (canonical) form.elements.estado.value = canonical;
  };

  const openForm = (appointment = null) => {
    editingId = appointment?.idCita ?? null;
    form.reset();
    title.textContent = editingId ? "Editar cita" : "Nueva cita";
    const appointmentPet = pets.find((pet) => String(pet.idMascota) === String(appointment?.idMascota));
    const customerId = appointmentPet?.idUsuario;
    form.elements.idCliente.value = customerId == null ? "" : String(customerId);
    updatePetOptions(appointment?.idMascota ?? null);
    form.elements.idServicio.value = appointment?.idServicio == null ? "" : String(appointment.idServicio);
    updateCompatibleVeterinarians(appointment?.idVeterinario ?? null);
    form.elements.fecha.value = appointment?.fecha || "";
    form.elements.hora.value = "";
    statusOptions(appointment?.estado || null);
    if (editingId) {
      statusField.hidden = false;
      newStatusNote.hidden = true;
    } else {
      statusField.hidden = true;
      newStatusNote.hidden = false;
    }
    dialog.showModal();
    refreshAvailability().then(() => {
      if (appointment?.hora) {
        const currentTime = String(appointment.hora).slice(0, 5);
        const option = [...form.elements.hora.options].find((item) => item.value === currentTime && !item.disabled);
        if (option) form.elements.hora.value = currentTime;
      }
    });
  };

  const editAppointment = async (id) => {
    try {
      const appointment = await request(`citas/${encodeURIComponent(id)}`);
      openForm(appointment);
    } catch (error) {
      showFeedback(error.message, true);
    }
  };

  const cancelAppointment = async (appointment) => {
    if (normalizeStatus(appointment.estado) !== "PROGRAMADA") return;
    if (!window.confirm(`¿Deseas cancelar la cita #${appointment.idCita}? Se conservará en el historial.`)) return;
    try {
      await request(`citas/${encodeURIComponent(appointment.idCita)}`, { method: "DELETE" });
      showFeedback("Cita cancelada correctamente. El registro se conservó en el historial.");
      await loadData();
    } catch (error) {
      if (error.status === 403) {
        showFeedback("No tienes permisos para cancelar esta cita.", true);
      } else if (error.status === 409) {
        showFeedback("No se puede cancelar esta cita porque su estado ya cambió.", true);
      } else {
        showFeedback(error.message, true);
      }
    }
  };

  document.querySelector("#newAppointmentButton").addEventListener("click", () => {
    if (!clients.length || !pets.length || !veterinarians.length || !services.length) {
      showFeedback("No se pudieron cargar los catálogos necesarios para registrar una cita.", true);
      return;
    }
    openForm();
  });
  document.querySelector("#cancelAppointmentButton").addEventListener("click", () => dialog.close());
  form.elements.idCliente.addEventListener("change", () => {
    updatePetOptions();
    refreshAvailability();
  });
  form.elements.idServicio.addEventListener("change", () => {
    updateCompatibleVeterinarians();
    refreshAvailability();
  });
  form.elements.idVeterinario.addEventListener("change", refreshAvailability);
  form.elements.fecha.addEventListener("change", refreshAvailability);
  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (savingAppointment || !form.reportValidity()) return;
    const submitButton = form.querySelector('[type="submit"]');
    const selectedPet = pets.find((pet) => String(pet.idMascota) === form.elements.idMascota.value);
    const selectedClient = clients.find((client) => String(client.idUsuario) === form.elements.idCliente.value);
    const selectedService = services.find((service) => String(service.idServicio) === form.elements.idServicio.value);
    const selectedVeterinarian = veterinarians.find((vet) => String(vet.idVeterinario) === form.elements.idVeterinario.value);
    const time = form.elements.hora.value;
    const summary = `${fullName(selectedClient)} · ${selectedPet?.nombre || "mascota"} · ${selectedService?.nombre || "servicio"} · ${fullName(selectedVeterinarian)} · ${form.elements.fecha.value} ${time}`;
    if (!window.confirm(`${editingId ? "¿Confirmas reprogramar/actualizar" : "¿Confirmas registrar"} la cita?\n${summary}`)) return;
    const payload = {
      idMascota: Number(form.elements.idMascota.value),
      idVeterinario: Number(form.elements.idVeterinario.value),
      idServicio: Number(form.elements.idServicio.value),
      fecha: form.elements.fecha.value,
      hora: time.length === 5 ? `${time}:00` : time
    };
    const isEditing = Boolean(editingId);
    if (isEditing) payload.estado = form.elements.estado.value;
    savingAppointment = true;
    if (submitButton) submitButton.disabled = true;
    try {
      await request(isEditing ? `citas/${encodeURIComponent(editingId)}` : "citas", {
        method: isEditing ? "PUT" : "POST",
        body: JSON.stringify(payload)
      });
      dialog.close();
      showFeedback(isEditing ? "Cita actualizada correctamente." : "Cita registrada correctamente.");
      await loadData();
    } catch (error) {
      if (error.status === 409) {
        showFeedback("La disponibilidad cambió o existe un conflicto. Se actualizaron los horarios; elige una hora disponible e inténtalo de nuevo.", true);
        await refreshAvailability();
      } else {
        showFeedback(error.message, true);
      }
    } finally {
      savingAppointment = false;
      if (submitButton) submitButton.disabled = false;
    }
  });

  loadData();
})();
