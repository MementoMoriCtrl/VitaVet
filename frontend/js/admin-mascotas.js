(() => {
  if (new URLSearchParams(window.location.search).get("seccion") !== "mascotas") return;

  const token = window.VitaVetAuth?.getToken?.();
  if (!token) return;

  const tableBody = document.querySelector("#petsTableBody");
  const feedback = document.querySelector("#petsFeedback");
  const dialog = document.querySelector("#petDialog");
  const form = document.querySelector("#petForm");
  const ownerSelect = form.elements.idUsuario;
  const title = document.querySelector("#petDialogTitle");
  const historyDialog = document.querySelector("#clinicalHistoryDialog");
  const historyOwner = document.querySelector("#clinicalHistoryOwner");
  const historyEntries = document.querySelector("#clinicalHistoryEntries");
  const historyFeedback = document.querySelector("#clinicalHistoryFeedback");
  const historyDownload = document.querySelector("#downloadClinicalHistoryPdf");
  const newClinicalRecordButton = document.querySelector("#newClinicalRecordButton");
  const recordDialog = document.querySelector("#clinicalRecordDialog");
  const recordForm = document.querySelector("#clinicalRecordForm");
  const recordFeedback = document.querySelector("#clinicalRecordFeedback");
  let historyPetId = null;
  let savingRecord = false;
  let pets = [];
  let clients = [];
  let clientById = new Map();
  let editingId = null;
  let cargandoCatalogos = false;
  let catalogosListos = false;

  const showFeedback = (message, isError = false) => {
    feedback.textContent = message;
    feedback.hidden = false;
    feedback.classList.toggle("is-error", isError);
  };

  const errorMessage = (status) => ({
    403: "No tienes permisos para realizar esta acción.",
    404: "Mascota o propietario no encontrado.",
    409: "No se pudo completar la operación porque hay información relacionada.",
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
          .find((value) => typeof value === "string" && value.trim());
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

  const fullName = (user) => [user?.nombre, user?.apellido]
    .filter((part) => typeof part === "string" && part.trim())
    .map((part) => part.trim())
    .join(" ");

  const addCell = (row, value) => {
    const cell = document.createElement("td");
    cell.textContent = value == null || value === "" ? "No disponible" : String(value);
    row.append(cell);
  };

  const renderPets = () => {
    if (!pets.length) {
      tableBody.innerHTML = '<tr><td colspan="9" class="admin-table-message">No hay mascotas registradas.</td></tr>';
      return;
    }
    const rows = pets.map((pet) => {
      const row = document.createElement("tr");
      const owner = clientById.get(String(pet.idUsuario));
      [pet.idMascota, pet.nombre, pet.tipo, pet.raza, pet.sexo, pet.edad, fullName(owner) || "No disponible"]
        .forEach((value) => addCell(row, value));
      const photoCell = document.createElement("td");
      const photo = document.createElement("img");
      const isCat = String(pet.tipo || "").toLocaleLowerCase("es").includes("gato");
      const fallbackPhoto = isCat
        ? "../assets/images/mascotas/nala.jpg"
        : "../assets/images/mascotas/milo.jpg";
      photo.className = "admin-pet-photo";
      photo.loading = "lazy";
      window.VitaVetPetPhotos?.setImage(photo, pet.fotoUrl, fallbackPhoto,
        `Fotografía de ${pet.nombre || "mascota"}`);
      photoCell.append(photo);
      row.append(photoCell);
      const actions = document.createElement("td");
      actions.className = "admin-user-actions";
      const editButton = document.createElement("button");
      editButton.type = "button";
      editButton.className = "admin-user-action";
      editButton.textContent = "Editar";
      editButton.addEventListener("click", () => editPet(pet.idMascota));
      const historyButton = document.createElement("button");
      historyButton.type = "button";
      historyButton.className = "admin-user-action";
      historyButton.textContent = "Ver historial";
      historyButton.addEventListener("click", () => openClinicalHistory(pet));
      const deleteButton = document.createElement("button");
      deleteButton.type = "button";
      deleteButton.className = "admin-user-action is-danger";
      deleteButton.textContent = "Eliminar";
      deleteButton.addEventListener("click", () => deletePet(pet));
      actions.append(historyButton, editButton, deleteButton);
      row.append(actions);
      return row;
    });
    tableBody.replaceChildren(...rows);
  };

  const loadOwners = async () => {
    const data = await request("usuarios");
    if (!Array.isArray(data)) throw new Error("La respuesta de propietarios no es válida.");
    clients = data.filter((user) => user?.rol === "CLIENTE");
    clientById = new Map(clients.map((user) => [String(user.idUsuario), user]));
    const options = [new Option("Selecciona un propietario", "")];
    clients.forEach((client) => options.push(new Option(fullName(client) || "No disponible", String(client.idUsuario))));
    ownerSelect.replaceChildren(...options);
  };

  const loadPets = async (loadClientCatalog = false) => {
    tableBody.innerHTML = '<tr><td colspan="9" class="admin-table-message">Cargando mascotas...</td></tr>';
    try {
      const [petData] = await Promise.all([
        request("mascotas"),
        loadClientCatalog ? loadOwners() : Promise.resolve()
      ]);
      if (!Array.isArray(petData)) throw new Error("La respuesta de mascotas no es válida.");
      pets = petData;
      const counter = document.querySelector("#countMascotas");
      if (counter) counter.textContent = String(pets.length);
      renderPets();
    } catch (error) {
      tableBody.innerHTML = '<tr><td colspan="9" class="admin-table-message">No se pudieron cargar las mascotas.</td></tr>';
      showFeedback(error.message, true);
    }
  };

  const openForm = async (pet = null) => {
    if (cargandoCatalogos) return;
    cargandoCatalogos = true;
    catalogosListos = false;
    editingId = pet?.idMascota ?? null;
    form.reset();
    title.textContent = editingId ? "Editar mascota" : "Nueva mascota";
    form.elements.nombre.value = pet?.nombre || "";
    form.elements.raza.value = pet?.raza || "";
    form.elements.edad.value = pet?.edad ?? "";
    ownerSelect.value = pet?.idUsuario == null ? "" : String(pet.idUsuario);
    dialog.showModal();
    const saveButton = form.querySelector('[type="submit"]');
    const message = document.querySelector("#petCatalogMessage");
    saveButton.disabled = true;
    message.hidden = false;
    message.textContent = "Cargando opciones...";
    const resultados = await Promise.allSettled([
      window.VitaVetCatalogos.cargar(form.elements.tipo, "tipos-animal", pet?.tipo || ""),
      window.VitaVetCatalogos.cargar(form.elements.sexo, "sexos", pet?.sexo || "")
    ]);
    cargandoCatalogos = false;
    const fallo = resultados.find((resultado) => resultado.status === "rejected");
    catalogosListos = !fallo;
    saveButton.disabled = !catalogosListos;
    message.textContent = fallo ? fallo.reason.message : "";
    message.hidden = !fallo;
  };

  const editPet = async (id) => {
    try {
      const pet = await request(`mascotas/${encodeURIComponent(id)}`);
      openForm(pet);
    } catch (error) {
      showFeedback(error.message, true);
    }
  };

  const renderClinicalHistory = (entries) => {
    historyEntries.replaceChildren();
    entries.forEach((entry) => {
        const article = document.createElement("article");
        article.className = "admin-user-form-note";
        const heading = document.createElement("h3");
        heading.textContent = `${entry.fechaAtencion || "Fecha no disponible"} · ${entry.motivoConsulta}`;
        article.append(heading);
        [
          ["Veterinario", entry.veterinario], ["Evaluación general", entry.evaluacionGeneral],
          ["Observaciones clínicas", entry.observacionesClinicas], ["Tratamiento o procedimiento", entry.tratamientoProcedimiento],
          ["Recomendaciones y seguimiento", entry.recomendacionesSeguimiento]
        ].forEach(([label, value]) => {
          const paragraph = document.createElement("p");
          paragraph.textContent = `${label}: ${value || "No disponible"}`;
          article.append(paragraph);
        });
        if (entry.demostracion) {
          const note = document.createElement("small");
          note.textContent = "Dato de demostración académica; no corresponde a una atención real.";
          article.append(note);
        }
        historyEntries.append(article);
    });
  };

  const loadClinicalHistory = async (confirmation = "") => {
    historyFeedback.hidden = true;
    historyFeedback.textContent = "";
    try {
      const data = await request(`mascotas/${encodeURIComponent(historyPetId)}/historial`);
      const entries = Array.isArray(data?.registros) ? data.registros : [];
      renderClinicalHistory(entries);
      if (confirmation || !entries.length) {
        historyFeedback.textContent = confirmation || "Esta mascota aún no tiene atenciones registradas.";
        historyFeedback.hidden = false;
      }
      historyDownload.disabled = false;
    } catch (error) {
      historyEntries.replaceChildren();
      historyFeedback.textContent = error.message;
      historyFeedback.hidden = false;
      historyDownload.disabled = true;
    }
  };

  const openClinicalHistory = async (pet) => {
    historyPetId = pet.idMascota;
    const age = Number(pet.edad);
    historyOwner.textContent = `${pet.nombre} · ${pet.tipo} · ${pet.raza} · ${age} ${age === 1 ? "año" : "años"} · Propietario: ${fullName(clientById.get(String(pet.idUsuario))) || "No disponible"}`;
    historyEntries.replaceChildren();
    historyFeedback.hidden = true;
    historyFeedback.textContent = "Cargando historial…";
    historyFeedback.hidden = false;
    historyDownload.disabled = true;
    historyDialog.showModal();
    await loadClinicalHistory();
  };

  const openClinicalRecordForm = () => {
    recordForm.reset();
    recordFeedback.hidden = true;
    recordFeedback.textContent = "";
    recordDialog.showModal();
  };

  newClinicalRecordButton.addEventListener("click", () => openClinicalRecordForm());

  document.querySelector("#cancelClinicalRecord").addEventListener("click", () => recordDialog.close());
  recordForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (savingRecord || !recordForm.reportValidity() || !historyPetId) return;
    savingRecord = true;
    const submitButton = recordForm.querySelector('[type="submit"]');
    submitButton.disabled = true;
    recordFeedback.hidden = true;
    try {
      const body = Object.fromEntries([
        "fechaAtencion", "motivoConsulta", "veterinario", "evaluacionGeneral", "observacionesClinicas",
        "tratamientoProcedimiento", "recomendacionesSeguimiento"
      ].map((key) => [key, recordForm.elements[key].value.trim()]));
      await request(`mascotas/${encodeURIComponent(historyPetId)}/historial/registros`, {
        method: "POST", body: JSON.stringify(body)
      });
      recordDialog.close();
      await loadClinicalHistory("Nueva atención registrada correctamente.");
    } catch (error) {
      recordFeedback.textContent = error.message || "No se pudo guardar la atención clínica.";
      recordFeedback.hidden = false;
    } finally {
      savingRecord = false;
      submitButton.disabled = false;
    }
  });

  const downloadClinicalHistoryPdf = async () => {
    if (!historyPetId) return;
    historyDownload.disabled = true;
    try {
      const response = await fetch(`http://localhost:8080/api/mascotas/${encodeURIComponent(historyPetId)}/historial/pdf`, {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (response.status === 401) { window.VitaVetAuth.logout(); return; }
      if (!response.ok) throw new Error("No se pudo descargar el historial clínico.");
      const url = URL.createObjectURL(await response.blob());
      const link = document.createElement("a");
      link.href = url;
      link.download = `historial-clinico-mascota-${historyPetId}.pdf`;
      link.click();
      URL.revokeObjectURL(url);
    } catch (error) {
      historyFeedback.textContent = error.message;
      historyFeedback.hidden = false;
    } finally { historyDownload.disabled = false; }
  };

  document.querySelector("#closeClinicalHistory").addEventListener("click", () => historyDialog.close());
  historyDownload.addEventListener("click", downloadClinicalHistoryPdf);

  const deletePet = async (pet) => {
    if (!window.confirm(`¿Deseas eliminar la mascota ${pet.nombre}?`)) return;
    try {
      await request(`mascotas/${encodeURIComponent(pet.idMascota)}`, { method: "DELETE" });
      showFeedback("Mascota eliminada correctamente.");
      await loadPets();
    } catch (error) {
      const relatedFailure = error.status === 409 || /foreign.?key|constraint|integrity|relacionad/i.test(error.message);
      showFeedback(relatedFailure
        ? "No se puede eliminar esta mascota porque tiene información relacionada."
        : error.message, true);
    }
  };

  document.querySelector("#newPetButton").addEventListener("click", () => {
    if (!clients.length) {
      showFeedback("No hay usuarios CLIENTE disponibles para asignar como propietario.", true);
      return;
    }
    openForm();
  });
  document.querySelector("#cancelPetButton").addEventListener("click", () => dialog.close());
  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (!catalogosListos || !form.reportValidity()) return;
    const age = form.elements.edad.valueAsNumber;
    if (!Number.isInteger(age) || age < 0) {
      showFeedback("La edad debe ser un número entero igual o mayor que cero.", true);
      return;
    }
    if (!ownerSelect.value) {
      showFeedback("Selecciona un propietario.", true);
      return;
    }
    const payload = {
      idUsuario: Number(ownerSelect.value),
      nombre: form.elements.nombre.value.trim(),
      tipo: form.elements.tipo.value.trim(),
      raza: form.elements.raza.value.trim(),
      sexo: form.elements.sexo.value.trim(),
      edad: age
    };
    const isEditing = Boolean(editingId);
    try {
      await request(isEditing ? `mascotas/${encodeURIComponent(editingId)}` : "mascotas", {
        method: isEditing ? "PUT" : "POST",
        body: JSON.stringify(payload)
      });
      dialog.close();
      showFeedback(isEditing ? "Mascota actualizada correctamente." : "Mascota registrada correctamente.");
      await loadPets();
    } catch (error) {
      showFeedback(error.message, true);
    }
  });

  loadPets(true);
})();
