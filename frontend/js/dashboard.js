/* Carga en el dashboard el nombre del usuario autenticado. */
(() => {
  const formatDashboardPetAge = (years, months = 0) => {
    const yearCount = Number(years);
    const monthCount = Number(months || 0);
    const parts = [];
    if (Number.isFinite(yearCount) && (yearCount > 0 || monthCount === 0)) parts.push(`${yearCount} ${yearCount === 1 ? "año" : "años"}`);
    if (Number.isFinite(monthCount) && monthCount > 0) parts.push(`${monthCount} ${monthCount === 1 ? "mes" : "meses"}`);
    return parts.join(" y ");
  };
  const greeting = document.querySelector(".dashboard-intro .page-title");
  const userMenuName = document.querySelector(".dashboard-user-trigger span");
  const petsList = document.querySelector(".pets-list");
  const careList = document.querySelector("#upcomingCareList");
  const careMessage = document.querySelector("#upcomingCareMessage");
  const token = sessionStorage.getItem("vitaVetToken");

  if (!token) return;

  const loadUpcomingCare = async () => {
    if (!careList || !careMessage) return;
    try {
      const headers = { Authorization: `Bearer ${token}` };
      const [appointmentsResponse, petsResponse, servicesResponse] = await Promise.all([
        fetch("http://localhost:8080/api/citas", { headers, cache: "no-store" }),
        fetch("http://localhost:8080/api/mascotas", { headers, cache: "no-store" }),
        fetch("http://localhost:8080/api/servicios", { headers, cache: "no-store" })
      ]);
      if ([appointmentsResponse, petsResponse, servicesResponse].some((response) => response.status === 401)) {
        window.VitaVetAuth.logout();
        return;
      }
      if (![appointmentsResponse, petsResponse, servicesResponse].every((response) => response.ok)) {
        throw new Error("No se pudieron cargar cuidados próximos.");
      }
      const [appointments, pets, services] = await Promise.all([
        appointmentsResponse.json(), petsResponse.json(), servicesResponse.json()
      ]);
      const today = new Date();
      const todayKey = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-${String(today.getDate()).padStart(2, "0")}`;
      const upcoming = window.VitaVetUpcomingCare?.buildUpcomingCare(appointments, pets, services, todayKey);
      if (!Array.isArray(upcoming)) throw new Error("No se pudieron procesar cuidados próximos.");
      careList.replaceChildren();
      if (!upcoming.length) {
        careList.hidden = true;
        careMessage.textContent = "No tienes cuidados próximos programados";
        careMessage.hidden = false;
        return;
      }
      const cards = upcoming.map((care) => {
        const article = document.createElement("article");
        article.className = "care-card";
        const icon = document.createElement("span");
        icon.className = "care-icon";
        icon.setAttribute("aria-hidden", "true");
        icon.textContent = "✓";
        const details = document.createElement("div");
        const pet = document.createElement("p");
        pet.className = "care-pet";
        pet.textContent = care.mascota.nombre;
        const service = document.createElement("span");
        service.className = "care-label";
        service.textContent = care.servicio.nombre;
        const date = document.createElement("span");
        date.className = "care-date";
        date.textContent = new Intl.DateTimeFormat("es-PE", { dateStyle: "long" })
          .format(new Date(`${care.fecha}T00:00:00`));
        if (care.hora) date.textContent += ` · ${care.hora.slice(0, 5)}`;
        details.append(pet, service, date);
        article.append(icon, details);
        return article;
      });
      careList.replaceChildren(...cards);
      careList.hidden = false;
      careMessage.hidden = true;
    } catch {
      careList.replaceChildren();
      careList.hidden = true;
      careMessage.textContent = "No se pudieron cargar cuidados próximos.";
      careMessage.hidden = false;
    }
  };
  loadUpcomingCare();

  if (greeting && userMenuName) {
    fetch("http://localhost:8080/api/usuarios/me", {
      method: "GET",
      headers: {
        Authorization: `Bearer ${token}`,
      },
    })
      .then((response) => {
        if (!response.ok) return null;
        return response.json();
      })
      .then((user) => {
        if (!user || typeof user.nombre !== "string" || !user.nombre.trim()) return;

        const nombre = user.nombre.trim();
        const apellido = typeof user.apellido === "string" ? user.apellido.trim() : "";
        greeting.textContent = `Buenos días, ${nombre}`;
        if (apellido) userMenuName.textContent = `${nombre} ${apellido}`;
      })
      .catch(() => {
        // Si el backend no responde, se conservan los textos demo del dashboard.
      });
  }

  if (!petsList) return;

  const mascotaImages = {
    oliver: "../assets/images/mascotas/milo.jpg",
    snow: "../assets/images/mascotas/nala.jpg",
  };
  const fallbackImages = {
    gato: "../assets/images/mascotas/nala.jpg",
    default: "../assets/images/mascotas/milo.jpg",
  };
  const showEmptyPetsMessage = () => {
    const message = document.createElement("p");
    message.className = "pet-card-detail";
    message.textContent = "No tienes mascotas registradas.";
    petsList.replaceChildren(message);
  };

  fetch("http://localhost:8080/api/mascotas", {
    method: "GET",
    headers: {
      Authorization: `Bearer ${token}`,
    },
  })
    .then((response) => {
      if (!response.ok) return null;
      return response.json();
    })
    .then((mascotas) => {
      if (!Array.isArray(mascotas)) return;

      const template = petsList.querySelector(".pet-card");
      if (!template) return;

      const mascotasValidas = mascotas.filter((mascota) =>
        mascota
        && typeof mascota.nombre === "string"
        && mascota.nombre.trim()
        && typeof mascota.tipo === "string"
        && typeof mascota.raza === "string"
        && mascota.edad !== undefined
        && mascota.edad !== null,
      );

      if (!mascotasValidas.length) {
        showEmptyPetsMessage();
        return;
      }

      const cards = mascotasValidas.map((mascota) => {
        const card = template.cloneNode(true);
        const name = card.querySelector(".pet-card-name");
        const detail = card.querySelector(".pet-card-detail");
        const image = card.querySelector(".pet-avatar-image");
        const normalizedName = mascota.nombre.trim().toLocaleLowerCase("es");
        const normalizedType = mascota.tipo.trim().toLocaleLowerCase("es");

        if (name) name.textContent = mascota.nombre.trim();
        if (detail) detail.textContent = `${mascota.tipo} · ${mascota.raza} · ${formatDashboardPetAge(mascota.edad, mascota.edadMeses)}`;
        if (image) {
          const fallback = mascotaImages[normalizedName]
            || fallbackImages[normalizedType]
            || fallbackImages.default;
          window.VitaVetPetPhotos?.setImage(image, mascota.fotoUrl, fallback,
            `${mascota.nombre.trim()}, ${mascota.raza}`);
        }
        return card;
      });

      petsList.replaceChildren(...cards);
    })
    .catch(() => {
      // Si el backend no responde, se conserva la lista demo actual.
    });
})();
