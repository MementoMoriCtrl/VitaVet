/* Validación local del formulario de registro de mascota. */
(() => {
  const form = document.querySelector("#petRegistrationForm");
  if (!form) return;

  const userMenuButton = document.querySelector(".dashboard-user-trigger");
  const userMenuText = userMenuButton?.querySelector("span");
  const currentUser = window.VitaVetAuth?.getCurrentUser?.();
  const fullName = [currentUser?.nombre, currentUser?.apellido]
    .filter((part) => typeof part === "string" && part.trim())
    .map((part) => part.trim())
    .join(" ");

  if (fullName && userMenuText) {
    userMenuText.textContent = fullName;
    userMenuButton.setAttribute("aria-label", `Menú de usuario de ${fullName}`);
  }

  const fields = [
    [form.elements.nombre, "Ingresa el nombre de la mascota."],
    [form.elements.tipo, "Selecciona el tipo de mascota."],
    [form.elements.raza, "Ingresa la raza de la mascota."],
    [form.elements.sexo, "Selecciona el sexo de la mascota."]
  ];
  const ageInput = form.elements.edad;
  const photoInput = form.elements.foto;
  const photoPreview = document.querySelector("#petPhotoPreview");
  const formMessage = document.querySelector("#petFormMessage");
  const submitButton = form.querySelector('button[type="submit"]');
  const maxPhotoBytes = 5 * 1024 * 1024;
  const allowedPhotoTypes = new Set(["image/jpeg", "image/png", "image/webp"]);
  let isSubmitting = false;
  let catalogsReady = false;
  let selectedPhoto = null;
  let photoValidationError = "";
  let previewObjectUrl = null;
  let createdPetId = null;
  let registrationCompleted = false;

  if (submitButton) submitButton.disabled = true;

  const showFormMessage = (message, includeLoginLink = false) => {
    if (!formMessage) return;
    formMessage.replaceChildren(document.createTextNode(message));
    if (includeLoginLink) {
      formMessage.append(" ");
      const loginLink = document.createElement("a");
      loginLink.href = "login.html";
      loginLink.textContent = "Volver al inicio de sesión";
      formMessage.append(loginLink);
    }
    formMessage.hidden = false;
  };

  const showPhotoError = (message) => {
    photoValidationError = message || "";
    const error = document.querySelector("#foto-error");
    if (message) {
      photoInput.setAttribute("aria-invalid", "true");
      if (error) { error.textContent = message; error.hidden = false; }
      return;
    }
    photoInput.removeAttribute("aria-invalid");
    if (error) { error.textContent = ""; error.hidden = true; }
  };

  const clearPreviewObjectUrl = () => {
    if (previewObjectUrl) URL.revokeObjectURL(previewObjectUrl);
    previewObjectUrl = null;
  };

  const defaultPhoto = () => form.elements.tipo.value.toLocaleLowerCase("es").includes("gato")
    ? "../assets/images/mascotas/nala.jpg"
    : "../assets/images/mascotas/milo.jpg";

  const preparePhotoForUpload = async (file) => {
    if (file.type !== "image/webp") return file;
    const bitmap = await createImageBitmap(file);
    try {
      if (bitmap.width > 4096 || bitmap.height > 4096 || bitmap.width * bitmap.height > 12_000_000) {
        throw new Error("La imagen supera las dimensiones permitidas.");
      }
      const canvas = document.createElement("canvas");
      canvas.width = bitmap.width;
      canvas.height = bitmap.height;
      const context = canvas.getContext("2d");
      if (!context) throw new Error("No se pudo preparar la imagen WEBP.");
      context.drawImage(bitmap, 0, 0);
      const png = await new Promise((resolve) => canvas.toBlob(resolve, "image/png"));
      if (!png) throw new Error("No se pudo convertir la imagen WEBP.");
      return new File([png], file.name.replace(/\.webp$/i, ".png"), { type: "image/png" });
    } finally {
      bitmap.close?.();
    }
  };

  const uploadSelectedPhoto = async (token) => {
    const uploadPhoto = await preparePhotoForUpload(selectedPhoto);
    const formData = new FormData();
    formData.append("foto", uploadPhoto);
    const response = await fetch(`http://localhost:8080/api/mascotas/${encodeURIComponent(createdPetId)}/foto`, {
      method: "PUT",
      headers: { Authorization: `Bearer ${token}` },
      body: formData
    });
    if (!response.ok) {
      const messages = {
        400: "La mascota se registró, pero la foto debe ser JPG, JPEG, PNG o WEBP y no superar 5 MB.",
        401: "La mascota se registró, pero tu sesión ya no es válida para cargar la foto.",
        404: "La mascota se registró, pero no se encontró para asociar la foto.",
        500: "La mascota se registró, pero no se pudo guardar la foto. Puedes reintentar sin duplicar la mascota."
      };
      throw new Error(messages[response.status] || "La mascota se registró, pero no se pudo cargar la foto. Puedes reintentar sin duplicarla.");
    }
    const updatedPet = await response.json();
    selectedPhoto = null;
    photoInput.value = "";
    clearPreviewObjectUrl();
    if (photoPreview) {
      await window.VitaVetPetPhotos?.setImage(photoPreview, updatedPet?.fotoUrl,
        defaultPhoto(), "Fotografía guardada de la mascota");
    }
  };

  Promise.all([
    window.VitaVetCatalogos.cargar(form.elements.tipo, "tipos-animal"),
    window.VitaVetCatalogos.cargar(form.elements.sexo, "sexos")
  ]).then(() => {
    catalogsReady = true;
    if (submitButton) submitButton.disabled = false;
  }).catch((error) => {
    showFormMessage(error.message || "No se pudieron cargar los tipos de animal y sexos. Revisa tu conexión e inténtalo nuevamente.");
  });

  photoInput.addEventListener("change", () => {
    clearPreviewObjectUrl();
    selectedPhoto = photoInput.files?.[0] || null;
    showPhotoError("");
    if (formMessage) formMessage.hidden = true;
    if (!selectedPhoto) {
      if (photoPreview) photoPreview.src = defaultPhoto();
      return;
    }
    const extension = selectedPhoto.name.split(".").pop()?.toLocaleLowerCase("en");
    if (!allowedPhotoTypes.has(selectedPhoto.type)
      || !["jpg", "jpeg", "png", "webp"].includes(extension)
      || selectedPhoto.size > maxPhotoBytes) {
      const isTooLarge = selectedPhoto.size > maxPhotoBytes;
      photoInput.value = "";
      selectedPhoto = null;
      showPhotoError(isTooLarge
        ? "La fotografía no debe superar 5 MB."
        : "Selecciona una imagen JPG, JPEG, PNG o WEBP de hasta 5 MB.");
      if (photoPreview) photoPreview.src = defaultPhoto();
      return;
    }
    previewObjectUrl = URL.createObjectURL(selectedPhoto);
    if (photoPreview) {
      photoPreview.src = previewObjectUrl;
      photoPreview.alt = `Vista previa de ${selectedPhoto.name}`;
    }
  });

  form.elements.tipo.addEventListener("change", () => {
    if (!selectedPhoto && photoPreview) photoPreview.src = defaultPhoto();
  });

  const clearFieldError = (input) => {
    const error = document.getElementById(`${input.id}-error`);
    input.removeAttribute("aria-invalid");
    if (error) {
      error.textContent = "";
      error.hidden = true;
    }
  };

  const showFieldError = (input, message) => {
    const error = document.getElementById(`${input.id}-error`);
    input.setAttribute("aria-invalid", "true");
    if (error) {
      error.textContent = message;
      error.hidden = false;
    }
  };

  [...fields.map(([input]) => input), ageInput].forEach((input) => {
    input.addEventListener("input", () => {
      clearFieldError(input);
      if (formMessage) formMessage.hidden = true;
    });
    input.addEventListener("change", () => {
      clearFieldError(input);
      if (formMessage) formMessage.hidden = true;
    });
  });

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (isSubmitting) return;
    if (formMessage) formMessage.hidden = true;
    if (!catalogsReady) {
      showFormMessage("No se pudieron cargar los tipos de animal y sexos. No es posible registrar la mascota hasta recuperar los catálogos.");
      return;
    }

    const token = sessionStorage.getItem("vitaVetToken");
    if (!token) {
      showFormMessage("Tu sesión no es válida.", true);
      return;
    }

    if (registrationCompleted) {
      if (!selectedPhoto) {
        showFormMessage("La mascota ya está registrada. Puedes continuar en Mis mascotas.");
        return;
      }
      isSubmitting = true;
      if (submitButton) submitButton.disabled = true;
      try {
        await uploadSelectedPhoto(token);
        showFormMessage("Fotografía guardada correctamente. Volviendo a Mis mascotas.");
        window.setTimeout(() => { window.location.href = "mascotas.html"; }, 900);
      } catch (error) {
        showFormMessage(error.message || "La mascota ya está registrada, pero no se pudo cargar la foto. Puedes reintentar.");
        if (submitButton) submitButton.textContent = "Reintentar fotografía";
      } finally {
        isSubmitting = false;
        if (submitButton) submitButton.disabled = false;
      }
      return;
    }

    const errors = [];
    fields.forEach(([input, message]) => {
      clearFieldError(input);
      if (!input.value.trim()) errors.push([input, message]);
    });

    clearFieldError(ageInput);
    const ageValue = ageInput.value.trim();
    const age = Number(ageValue);
    if (!ageValue) {
      errors.push([ageInput, "Ingresa la edad de la mascota."]);
    } else if (!Number.isInteger(age) || age < 0) {
      errors.push([ageInput, "La edad debe ser un número entero igual o mayor que 0."]);
    }

    if (errors.length) {
      errors.forEach(([input, message]) => showFieldError(input, message));
      errors[0][0].focus();
      return;
    }

    if (photoValidationError || (selectedPhoto && (selectedPhoto.size > maxPhotoBytes
      || !allowedPhotoTypes.has(selectedPhoto.type)))) {
      showPhotoError(photoValidationError || "Selecciona una imagen JPG, JPEG, PNG o WEBP de hasta 5 MB.");
      photoInput.focus();
      return;
    }

    const payload = {
      nombre: form.elements.nombre.value.trim(),
      tipo: form.elements.tipo.value,
      raza: form.elements.raza.value.trim(),
      sexo: form.elements.sexo.value,
      edad: age
    };

    isSubmitting = true;
    if (submitButton) submitButton.disabled = true;
    try {
      const response = await fetch("http://localhost:8080/api/mascotas", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`
        },
        body: JSON.stringify(payload)
      });
      if (response.status !== 200) {
        const messages = {
          400: "No se pudieron registrar los datos enviados.",
          401: "Tu sesión no es válida.",
          403: "No tienes permisos para registrar mascotas.",
          500: "Ocurrió un error en el servidor. Si no sabes si se registró, revisa Mis mascotas antes de volver a intentarlo."
        };
        showFormMessage(messages[response.status] || "No se pudo registrar la mascota.", response.status === 401);
        if (response.status >= 500) {
          if (submitButton) submitButton.disabled = true;
          return;
        }
        isSubmitting = false;
        if (submitButton) submitButton.disabled = false;
        return;
      }

      const createdPet = await response.json();
      const numericId = Number(createdPet?.idMascota);
      if (!Number.isSafeInteger(numericId) || numericId <= 0) {
        registrationCompleted = true;
        showFormMessage("La mascota se registró, pero el servidor no devolvió su ID. Revisa Mis mascotas; no vuelvas a registrarla.");
        return;
      }
      createdPetId = String(numericId);
      registrationCompleted = true;
      const registeredName = typeof createdPet?.nombre === "string" ? createdPet.nombre : payload.nombre;
      if (selectedPhoto) {
        try {
          await uploadSelectedPhoto(token);
          showFormMessage(`${registeredName} y su fotografía se registraron correctamente. Volviendo a Mis mascotas.`);
          window.setTimeout(() => { window.location.href = "mascotas.html"; }, 900);
        } catch (error) {
          showFormMessage(error.message || `${registeredName} se registró, pero no se pudo guardar su fotografía. Puedes reintentar sin duplicar la mascota.`);
          if (submitButton) submitButton.textContent = "Reintentar fotografía";
          isSubmitting = false;
          if (submitButton) submitButton.disabled = false;
        }
        return;
      }
      showFormMessage(`${registeredName} se registró correctamente. Volviendo a Mis mascotas.`);
      window.setTimeout(() => { window.location.href = "mascotas.html"; }, 900);
    } catch {
      showFormMessage("No se pudo confirmar el registro. Revisa Mis mascotas antes de volver a intentarlo para evitar duplicados.");
      if (submitButton) submitButton.disabled = true;
    }
  });
})();
