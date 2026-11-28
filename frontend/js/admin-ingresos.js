(() => {
  if (new URLSearchParams(window.location.search).get("seccion") !== "ingresos") return;
  const user = window.VitaVetAuth?.getCurrentUser?.();
  const token = window.VitaVetAuth?.getToken?.();
  if (!user || user.rol !== "ADMIN" || !token) return;

  const yearSelect = document.querySelector("#revenueYear");
  const annualTotal = document.querySelector("#annualRevenueTotal");
  const chart = document.querySelector("#monthlyRevenueChart");
  const message = document.querySelector("#monthlyRevenueMessage");
  if (!yearSelect || !annualTotal || !chart || !message) return;

  const monthLabels = ["Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic"];
  const currentYear = Number(new Intl.DateTimeFormat("en-US", {
    timeZone: "America/Lima", year: "numeric"
  }).format(new Date()));
  const currency = (value) => `S/ ${Number(value).toLocaleString("es-PE", {
    minimumFractionDigits: 2, maximumFractionDigits: 2
  })}`;
  let requestVersion = 0;

  for (let year = currentYear; year >= 2000; year--) {
    const option = document.createElement("option");
    option.value = String(year);
    option.textContent = String(year);
    yearSelect.append(option);
  }

  const showMessage = (text, isError = false) => {
    message.textContent = text;
    message.hidden = false;
    message.classList.toggle("is-error", isError);
  };

  const renderChart = (data) => {
    const valuesByMonth = new Map(data.meses.map((entry) => [Number(entry.mes), Number(entry.monto)]));
    const amounts = monthLabels.map((_, index) => {
      const amount = valuesByMonth.get(index + 1) ?? 0;
      return Number.isFinite(amount) && amount >= 0 ? amount : 0;
    });
    const maxAmount = Math.max(...amounts);
    const months = amounts.map((amount, index) => {
      const item = document.createElement("div");
      item.className = "admin-revenue-month";
      item.setAttribute("role", "listitem");
      item.setAttribute("aria-label", `${monthLabels[index]}: ${currency(amount)}`);

      const value = document.createElement("span");
      value.className = "admin-revenue-month-value";
      value.textContent = currency(amount);

      const plot = document.createElement("div");
      plot.className = "admin-revenue-month-plot";
      plot.setAttribute("aria-hidden", "true");
      const bar = document.createElement("div");
      bar.className = "admin-revenue-month-bar";
      const height = maxAmount > 0 ? (amount / maxAmount) * 100 : 0;
      bar.style.setProperty("--bar-height", `${height}%`);
      bar.style.setProperty("--bar-min-height", amount > 0 ? "0.25rem" : "0");
      plot.append(bar);

      const label = document.createElement("span");
      label.className = "admin-revenue-month-label";
      label.textContent = monthLabels[index];
      item.append(value, plot, label);
      return item;
    });
    chart.replaceChildren(...months);
    chart.hidden = false;
    annualTotal.textContent = currency(data.totalAnual);
    showMessage(maxAmount > 0 ? "Importes de pagos verificados por fecha de confirmación." : "No hay ingresos verificados para el año seleccionado.");
  };

  const loadYear = async () => {
    const version = ++requestVersion;
    chart.hidden = true;
    annualTotal.textContent = "S/ 0.00";
    showMessage("Cargando ingresos…");
    try {
      const response = await fetch(`http://localhost:8080/api/pagos/ingresos-mensuales?anio=${encodeURIComponent(yearSelect.value)}`, {
        headers: { Authorization: `Bearer ${token}` },
        cache: "no-store"
      });
      if (response.status === 401) {
        window.VitaVetAuth.logout();
        return;
      }
      if (!response.ok) throw new Error(response.status === 403
        ? "No tienes permisos para consultar los ingresos."
        : "No se pudieron cargar los ingresos del año seleccionado.");
      const data = await response.json();
      if (version !== requestVersion) return;
      if (Number(data.anio) !== Number(yearSelect.value) || !Array.isArray(data.meses)
          || !Number.isFinite(Number(data.totalAnual))) {
        throw new Error("El servidor devolvió un resumen de ingresos no válido.");
      }
      renderChart(data);
    } catch (error) {
      if (version !== requestVersion) return;
      chart.replaceChildren();
      chart.hidden = true;
      annualTotal.textContent = "—";
      showMessage(error.message || "No se pudieron cargar los ingresos.", true);
    }
  };

  yearSelect.addEventListener("change", loadYear);
  loadYear();
})();
