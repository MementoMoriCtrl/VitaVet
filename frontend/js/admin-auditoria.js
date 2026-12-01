(() => {
  const section = document.querySelector("#adminAuditModule");
  if (!section || section.hidden) return;
  const token = sessionStorage.getItem("vitaVetToken");
  const form = document.querySelector("#auditFilters");
  const tbody = document.querySelector("#auditTableBody");
  const feedback = document.querySelector("#auditFeedback");
  const dialog = document.querySelector("#auditDetailDialog");
  let page = 0;
  let totalPages = 0;
  const size = 25;
  const api = "http://localhost:8080/api/auditoria";
  const readFilters = () => Object.fromEntries(new FormData(form).entries());
  const params = (extra = {}) => {
    const query = new URLSearchParams();
    Object.entries({ ...readFilters(), ...extra }).forEach(([key, value]) => {
      if (value !== "" && value != null) query.set(key, value);
    });
    return query;
  };
  const request = async (url, options = {}) => {
    const response = await fetch(url, { ...options, headers: { Authorization: `Bearer ${token}`, ...(options.headers || {}) } });
    if (response.status === 401) { window.VitaVetAuth?.logout?.(); throw new Error("La sesión expiró."); }
    if (!response.ok) throw new Error(response.status === 403 ? "No tienes permiso para consultar estos informes." : `No se pudo completar la consulta (${response.status}).`);
    return response;
  };
  const showError = (message) => { feedback.textContent = message; feedback.classList.add("is-error"); feedback.hidden = false; };
  const hideError = () => { feedback.hidden = true; feedback.classList.remove("is-error"); };
  const cell = (row, value) => { const td = document.createElement("td"); td.textContent = value == null || value === "" ? "—" : String(value); row.append(td); return td; };
  const emptyRow = (message) => { const row = document.createElement("tr"); const td = document.createElement("td"); td.colSpan = 8; td.className = "admin-table-message"; td.textContent = message; row.append(td); tbody.replaceChildren(row); };
  const formatDate = (value) => value ? new Intl.DateTimeFormat("es-PE", { dateStyle: "short", timeStyle: "medium" }).format(new Date(value)) : "—";

  async function loadStats() {
    const data = await (await request(`${api}/estadisticas?${params()}`)).json();
    document.querySelector("#auditTotal").textContent = data.totalActividades;
    document.querySelector("#auditToday").textContent = data.actividadesDelDia;
    document.querySelector("#auditUsers").textContent = data.usuariosActivos;
    document.querySelector("#auditFailed").textContent = data.operacionesFallidas;
  }
  async function loadRows() {
    emptyRow("Cargando actividades…");
    const query = params({ pagina: page, tamano: size });
    const data = await (await request(`${api}?${query}`)).json();
    totalPages = data.totalPages || 0;
    document.querySelector("#auditPageInfo").textContent = `${data.totalElements || 0} actividades · Página ${data.totalPages ? page + 1 : 0} de ${data.totalPages || 0}`;
    document.querySelector("#auditPrevious").disabled = page <= 0;
    document.querySelector("#auditNext").disabled = page + 1 >= totalPages;
    if (!data.content?.length) { emptyRow("No se encontraron actividades para estos filtros."); return; }
    const rows = data.content.map((item) => {
      const row = document.createElement("tr");
      cell(row, item.idAuditoria); cell(row, formatDate(item.fechaHora)); cell(row, item.usuarioResponsable);
      cell(row, item.modulo); cell(row, item.accion); cell(row, item.descripcion);
      const result = cell(row, item.resultado); const badge = document.createElement("span");
      badge.className = `admin-audit-result${item.resultado === "FALLIDA" ? " is-failed" : ""}`;
      badge.textContent = item.resultado === "EXITOSA" ? "Exitosa" : "Fallida"; result.replaceChildren(badge);
      const detail = cell(row, ""); const button = document.createElement("button"); button.type = "button";
      button.className = "admin-users-secondary"; button.textContent = "Ver"; button.setAttribute("aria-label", `Ver actividad ${item.idAuditoria}`);
      button.addEventListener("click", () => showDetail(item.idAuditoria)); detail.append(button);
      return row;
    });
    tbody.replaceChildren(...rows);
  }
  async function refresh() {
    hideError();
    try { await Promise.all([loadStats(), loadRows()]); } catch (error) { emptyRow(error.message); showError(error.message); }
  }
  async function showDetail(id) {
    hideError();
    try {
      const item = await (await request(`${api}/${encodeURIComponent(id)}`)).json();
      const fields = [["Identificador", item.idAuditoria], ["Usuario responsable", item.usuarioResponsable], ["ID de usuario", item.idUsuario], ["Fecha y hora", formatDate(item.fechaHora)], ["Módulo", item.modulo], ["Operación", item.accion], ["Descripción", item.descripcion], ["Resultado", item.resultado], ["Registro afectado", [item.entidad, item.idEntidad].filter(Boolean).join(" # ")], ["Dirección IP", item.ipOrigen], ["Información adicional", item.detalles]];
      const dl = document.querySelector("#auditDetailContent");
      dl.replaceChildren(...fields.flatMap(([label, value]) => { const dt = document.createElement("dt"); dt.textContent = label; const dd = document.createElement("dd"); dd.textContent = value == null || value === "" ? "—" : String(value); return [dt, dd]; }));
      dialog.showModal();
    } catch (error) { showError(error.message); }
  }
  form.addEventListener("submit", (event) => { event.preventDefault(); page = 0; refresh(); });
  document.querySelector("#auditClear").addEventListener("click", () => { form.reset(); page = 0; refresh(); });
  document.querySelector("#auditPrevious").addEventListener("click", () => { if (page > 0) { page--; refresh(); } });
  document.querySelector("#auditNext").addEventListener("click", () => { if (page + 1 < totalPages) { page++; refresh(); } });
  document.querySelector("#closeAuditDetail").addEventListener("click", () => dialog.close());
  document.querySelector("#auditExport").addEventListener("click", async () => {
    hideError();
    try {
      const response = await request(`${api}/exportar/pdf?${params()}`);
      const blob = await response.blob(); const url = URL.createObjectURL(blob);
      const link = document.createElement("a"); link.href = url; link.download = "vitavet-informe-auditoria.pdf"; link.click(); URL.revokeObjectURL(url);
    } catch (error) { showError(error.message); }
  });
  refresh();
})();
