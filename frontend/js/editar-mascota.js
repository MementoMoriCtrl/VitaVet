/* Carga y valida localmente el formulario de edición de mascota. */
(() => {
  const form = document.querySelector("#editPetForm");
  if (!form) return;

  const message = document.querySelector("#editPetMessage");
  const cancelLink = document.querySelector("#cancelEditPet");
  const submitButton = form.querySelector('button[type="submit"]');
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
  const photoPreview = document.querySelector("#editPetPhotoPreview");
  const maxPhotoBytes = 5 * 1024 * 1024;
  const allowedPhotoTypes = new Set(["image/jpeg", "image/png", "image/webp"]);
  let petLoaded = false;
  let isSaving = false;
  let selectedPhoto = null;
  let photoValidationError = "";
  let previewObjectUrl = null;
  let currentPhotoUrl = "";
  let currentPhotoFallback = "";
  const setMessage = (text) => {
    if (message) {
      message.textContent = text;
      message.hidden = !text;
    }
  };

  if (submitButton) submitButton.disabled = true;

  const queryId = new URLSearchParams(window.location.search).get("mascota");
  const numericId = Number(queryId);
  if (!queryId || !/^\d+$/.test(queryId) || !Number.isSafeInteger(numericId) || numericId <= 0) {
    setMessage("No se indicó un ID válido de mascota.");
    return;
  }

  const petId = String(numericId);
  if (cancelLink) cancelLink.href = `perfil-mascota.html?mascota=${encodeURIComponent(petId)}`;

  const token = sessionStorage.getItem("vitaVetToken");
  if (!token) {
    setMessage("La sesión no es válida. Inicia sesión para continuar.");
    return;
  }

  const clearFieldError = (input) => {
    const error = document.getElementById(`${input.id}-error`);
    input.removeAttribute("aria-invalid");
    if (error) {
      error.textContent = "";
      error.hidden = true;
    }
  };

  const showFieldError = (input, text) => {
    const error = document.getElementById(`${input.id}-error`);
    input.setAttribute("aria-invalid", "true");
    if (error) {
      error.textContent = text;
      error.hidden = false;
    }
  };

  const showPhotoError = (text) => {
    photoValidationError = text || "";
    const error = document.getElementById("foto-error");
    if (text) {
      photoInput.setAttribute("aria-invalid", "true");
      if (error) { error.textContent = text; error.hidden = false; }
      setMessage(text);
      return;
    }
    photoInput.removeAttribute("aria-invalid");
    if (error) { error.textContent = ""; error.hidden = true; }
  };

  const clearPreviewObjectUrl = () => {
    if (previewObjectUrl) URL.revokeObjectURL(previewObjectUrl);
    previewObjectUrl = null;
  };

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
      const fileName = file.name.replace(/\.webp$/i, ".png");
      return new File([png], fileName, { type: "image/png" });
    } finally {
      bitmap.close?.();
    }
  };

  const setFormEnabled = (enabled) => {
    [...fields.map(([input]) => input), ageInput].forEach((input) => {
      input.disabled = !enabled;
    });
    if (submitButton) submitButton.disabled = !enabled;
  };

  setFormEnabled(false);

  fetch(`http://localhost:8080/api/mascotas/${encodeURIComponent(petId)}`, {
    method: "GET",
    headers: {
      Authorization: `Bearer ${token}`
    }
  })
    .then((response) => {
      if (response.status === 401) throw new Error("unauthorized");
      if (response.status === 403) throw new Error("forbidden");
      if (response.status === 404) throw new Error("not-found");
      if (!response.ok) throw new Error("request-failed");
      return response.json();
    })
    .then(async (pet) => {
      if (!pet || typeof pet !== "object"
        || typeof pet.nombre !== "string"
        || typeof pet.tipo !== "string"
        || typeof pet.raza !== "string"
        || typeof pet.sexo !== "string"
        || typeof pet.edad !== "number") {
        throw new Error("invalid-response");
      }

      try {
        await Promise.all([
          window.VitaVetCatalogos.cargar(form.elements.tipo, "tipos-animal", pet.tipo),
          window.VitaVetCatalogos.cargar(form.elements.sexo, "sexos", pet.sexo)
        ]);
      } catch {
        throw new Error("catalog-error");
      }

      form.elements.nombre.value = pet.nombre;
      form.elements.tipo.value = pet.tipo;
      form.elements.raza.value = pet.raza;
      form.elements.sexo.value = pet.sexo;
      ageInput.value = String(pet.edad);
      currentPhotoFallback = pet.tipo.toLocaleLowerCase("es").includes("gato")
        ? "../assets/images/mascotas/nala.jpg" : "../assets/images/mascotas/milo.jpg";
      currentPhotoUrl = pet.fotoUrl || "";
      if (photoPreview) {
        photoPreview.hidden = false;
        window.VitaVetPetPhotos?.setImage(photoPreview, currentPhotoUrl, currentPhotoFallback,
          `Fotografía actual de ${pet.nombre}`);
      }
      petLoaded = true;
      setFormEnabled(true);
      setMessage("");
    })
    .catch((error) => {
      const messages = {
        unauthorized: "La sesión no es válida. Inicia sesión nuevamente.",
        forbidden: "No tienes permisos para consultar esta mascota.",
        "not-found": "No se encontró la mascota solicitada.",
        "invalid-response": "No se pudieron cargar los datos de la mascota.",
        "catalog-error": "No se pudieron cargar los tipos de animal y sexos. Revisa tu conexión e inténtalo nuevamente."
      };
      setMessage(messages[error.message] || "No se pudo conectar con el servidor.");
    });

  const clearErrorsAndMessage = (input) => {
    clearFieldError(input);
    setMessage("");
  };

  [...fields.map(([input]) => input), ageInput].forEach((input) => {
    input.addEventListener("input", () => clearErrorsAndMessage(input));
    input.addEventListener("change", () => clearErrorsAndMessage(input));
  });

  photoInput.addEventListener("change", () => {
    clearPreviewObjectUrl();
    selectedPhoto = photoInput.files?.[0] || null;
    showPhotoError("");
    setMessage("");
    if (!selectedPhoto) {
      if (photoPreview && currentPhotoUrl) {
        window.VitaVetPetPhotos?.setImage(photoPreview, currentPhotoUrl, currentPhotoFallback,
          "Fotografía actual de la mascota");
      } else if (photoPreview) {
        photoPreview.src = currentPhotoFallback;
      }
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
      if (photoPreview && currentPhotoUrl) photoPreview.src = currentPhotoUrl;
      return;
    }
    previewObjectUrl = URL.createObjectURL(selectedPhoto);
    if (photoPreview) {
      photoPreview.src = previewObjectUrl;
      photoPreview.alt = `Vista previa de ${selectedPhoto.name}`;
    }
  });

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (!petLoaded || isSaving) return;
    const errors = [];

    fields.forEach(([input, text]) => {
      clearFieldError(input);
      if (!input.value.trim()) errors.push([input, text]);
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
      errors.forEach(([input, text]) => showFieldError(input, text));
      setMessage("Revisa los campos señalados.");
      errors[0][0].focus();
      return;
    }

    if (selectedPhoto && (selectedPhoto.size > maxPhotoBytes || !allowedPhotoTypes.has(selectedPhoto.type))) {
      showPhotoError("Selecciona una imagen JPG, JPEG, PNG o WEBP de hasta 5 MB.");
      photoInput.focus();
      return;
    }
    if (photoValidationError) {
      showPhotoError(photoValidationError);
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

    isSaving = true;
    if (submitButton) submitButton.disabled = true;

    let uploadPhoto = null;
    try {
      if (selectedPhoto) uploadPhoto = await preparePhotoForUpload(selectedPhoto);
    } catch (error) {
      setMessage(error.message || "No se pudo preparar la fotografía seleccionada.");
      isSaving = false;
      if (submitButton) submitButton.disabled = false;
      return;
    }

    let redirectAfterSuccess = false;
    fetch(`http://localhost:8080/api/mascotas/${encodeURIComponent(petId)}`, {
      method: "PUT",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${token}`
      },
      body: JSON.stringify(payload)
    })
      .then(async (response) => {
        if (response.status === 200) {
          if (selectedPhoto) {
            const formData = new FormData();
            formData.append("foto", uploadPhoto);
            const photoResponse = await fetch(`http://localhost:8080/api/mascotas/${encodeURIComponent(petId)}/foto`, {
              method: "PUT",
              headers: { Authorization: `Bearer ${token}` },
              body: formData
            });
            if (!photoResponse.ok) {
              const photoMessages = {
                400: "Los datos se guardaron, pero la foto debe ser JPG, JPEG, PNG o WEBP y no superar 5 MB.",
                401: "Los datos se guardaron, pero la sesión ya no es válida para actualizar la foto.",
                404: "Los datos se guardaron, pero no se encontró la mascota para actualizar la foto.",
                500: "Los datos se guardaron, pero no se pudo guardar la nueva foto. La foto anterior se conservó."
              };
              setMessage(photoMessages[photoResponse.status] || "Los datos se guardaron, pero no se pudo actualizar la fotografía.");
              return;
            }
            const updatedPet = await photoResponse.json();
            currentPhotoUrl = updatedPet.fotoUrl || currentPhotoUrl;
            selectedPhoto = null;
            photoInput.value = "";
            clearPreviewObjectUrl();
            if (photoPreview) window.VitaVetPetPhotos?.setImage(photoPreview, currentPhotoUrl,
              currentPhotoFallback, "Fotografía actualizada de la mascota");
          }
          setMessage("Cambios guardados correctamente. Volviendo al perfil de la mascota.");
          redirectAfterSuccess = true;
          window.setTimeout(() => {
            window.location.href = `perfil-mascota.html?mascota=${encodeURIComponent(petId)}`;
          }, 900);
          return;
        }

        const messages = {
          400: "Los datos enviados no son válidos.",
          401: "La sesión ya no es válida.",
          403: "No tienes permisos para editar esta mascota.",
          404: "La mascota no existe o no pertenece a tu usuario.",
          500: "Ocurrió un error en el servidor. Inténtalo más tarde."
        };
        setMessage(messages[response.status] || "No se pudieron guardar los cambios.");

        if (response.status === 401 && message) {
          message.append(" ");
          const loginLink = document.createElement("a");
          loginLink.href = "login.html";
          loginLink.textContent = "Volver al inicio de sesión";
          message.append(loginLink);
        }
      })
      .catch(() => {
        setMessage("No se pudo conectar con el servidor. Inténtalo nuevamente.");
      })
      .finally(() => {
        if (!redirectAfterSuccess) {
          isSaving = false;
          if (submitButton) submitButton.disabled = false;
        }
      });
  });
})();
