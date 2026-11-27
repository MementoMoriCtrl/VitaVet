const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const compatibility = require("../js/booking-compatibility.js");

const source = fs.readFileSync(path.join(__dirname, "../js/admin-citas.js"), "utf8");

function node() {
  const element = {
    value: "", disabled: false, hidden: false, children: [], listeners: {}, classList: { toggle() {} },
    addEventListener(name, callback) { this.listeners[name] = callback; },
    append(...items) { this.children.push(...items); },
    replaceChildren(...items) { this.children = items; },
    reset() {}, reportValidity() { return true; }, showModal() {}, close() {},
    querySelector() { return this.submitButton; }
  };
  Object.defineProperty(element, "options", { get() { return this.children; } });
  return element;
}

function setup({ slots = [], appointment = null, putStatus = 200 } = {}) {
  const nodes = new Map();
  const select = (selector) => {
    if (!nodes.has(selector)) nodes.set(selector, node());
    return nodes.get(selector);
  };
  const form = select("#appointmentForm");
  form.elements = {
    idCliente: node(), idMascota: node(), idVeterinario: node(), idServicio: node(),
    fecha: node(), hora: node(), estado: node()
  };
  form.submitButton = node();
  const currentAppointment = appointment || {
    idCita: 7, idMascota: 2, idVeterinario: 3, idServicio: 4,
    fecha: "2027-01-15", hora: "10:00:00", estado: "Programada"
  };
  const requests = [];
  const confirmations = [];
  const clients = [
    { idUsuario: 1, nombre: "Ana", apellido: "Vega", correo: "ana@example.test", rol: "CLIENTE" },
    { idUsuario: 9, nombre: "Luis", apellido: "Paz", rol: "CLIENTE" },
    { idUsuario: 10, nombre: "Admin", apellido: "User", rol: "ADMIN" }
  ];
  const pets = [
    { idMascota: 2, idUsuario: 1, nombre: "Luna", tipo: "Perro", raza: "Mestiza" },
    { idMascota: 8, idUsuario: 1, nombre: "Milo", tipo: "Gato" },
    { idMascota: 5, idUsuario: 9, nombre: "Nina", tipo: "Gato" }
  ];
  const veterinarians = [
    { idVeterinario: 3, nombre: "Valeria", apellido: "Torres", especialidad: "Medicina general" },
    { idVeterinario: 6, nombre: "Andrea", apellido: "Mendoza", especialidad: "Dermatología veterinaria" }
  ];
  const services = [
    { idServicio: 4, nombre: "Consulta general" },
    { idServicio: 5, nombre: "Consulta dermatológica" }
  ];
  const fetch = async (url, options = {}) => {
    requests.push({ url, options });
    if (url.includes("/citas/disponibilidad?")) {
      return jsonResponse(slots);
    }
    if (options.method === "DELETE") {
      currentAppointment.estado = "Cancelada";
      return { ok: true, status: 204, headers: { get: () => "" } };
    }
    if (options.method === "PUT") {
      if (putStatus !== 200) return { ok: false, status: putStatus, headers: { get: () => "application/json" }, json: async () => ({ message: "Conflicto de disponibilidad" }) };
      Object.assign(currentAppointment, JSON.parse(options.body));
      return jsonResponse(currentAppointment);
    }
    if (options.method === "POST") return jsonResponse({ idCita: 20 });
    if (url.endsWith("/usuarios")) return jsonResponse(clients);
    if (url.endsWith("/mascotas")) return jsonResponse(pets);
    if (url.endsWith("/veterinarios")) return jsonResponse(veterinarians);
    if (url.endsWith("/servicios")) return jsonResponse(services);
    if (url.endsWith("/citas/7")) return jsonResponse(currentAppointment);
    if (url.endsWith("/citas")) return jsonResponse([currentAppointment]);
    throw new Error(`Unexpected request ${url}`);
  };
  const window = {
    location: { search: "?seccion=citas" },
    VitaVetAuth: { getToken: () => "jwt", logout() {} },
    VitaVetBookingCompatibility: compatibility,
    confirm: (message) => { confirmations.push(message); return true; }
  };
  const context = vm.createContext({ window, fetch, Option: class { constructor(label, value) { this.textContent = label; this.value = value; this.disabled = false; } } });
  context.URLSearchParams = URLSearchParams;
  context.document = { querySelector: select, createElement: node };
  vm.runInContext(source, context);
  return { nodes, select, form, requests, confirmations, currentAppointment, pets, clients };
}

function jsonResponse(data) {
  return { ok: true, status: 200, headers: { get: () => "application/json" }, json: async () => data };
}

const tick = async () => { await new Promise((resolve) => setImmediate(resolve)); await new Promise((resolve) => setImmediate(resolve)); };

test("admin lista solo clientes y limita las mascotas al cliente seleccionado", async () => {
  const app = setup();
  await tick();
  const clientSelect = app.form.elements.idCliente;
  assert.deepEqual(clientSelect.children.slice(1).map((option) => option.textContent), ["Ana Vega · ana@example.test", "Luis Paz"]);

  clientSelect.value = "9";
  await clientSelect.listeners.change();
  const petSelect = app.form.elements.idMascota;
  assert.equal(petSelect.disabled, false);
  assert.equal(petSelect.children.length, 2);
  assert.equal(petSelect.children[1].value, "5");
  assert.match(petSelect.children[1].textContent, /Nina \(Luis Paz\)/);
});

test("consulta disponibilidad y muestra horarios libres y ocupados; refresca al cambiar fecha y veterinario", async () => {
  const app = setup({ slots: [
    { hora: "10:00:00", disponible: true },
    { hora: "10:30:00", disponible: false }
  ] });
  await tick();
  const form = app.form;
  form.elements.idCliente.value = "1";
  form.elements.idMascota.value = "2";
  form.elements.idServicio.value = "4";
  await form.elements.idServicio.listeners.change();
  assert.deepEqual(form.elements.idVeterinario.children.slice(1).map((option) => option.value), ["3"]);
  form.elements.idVeterinario.value = "3";
  form.elements.fecha.value = "2027-01-15";
  await form.elements.fecha.listeners.change();
  const hourOptions = form.elements.hora.children;
  assert.equal(hourOptions[1].value, "10:00");
  assert.equal(hourOptions[1].disabled, false);
  assert.equal(hourOptions[2].value, "10:30");
  assert.equal(hourOptions[2].disabled, true);
  assert.match(hourOptions[2].textContent, /Ocupado/);

  form.elements.fecha.value = "2027-01-16";
  await form.elements.fecha.listeners.change();
  form.elements.idVeterinario.value = "6";
  await form.elements.idVeterinario.listeners.change();
  const availability = app.requests.filter((item) => item.url.includes("/citas/disponibilidad?"));
  assert.ok(availability.some((item) => item.url.includes("fecha=2027-01-16")));
  assert.ok(availability.some((item) => item.url.includes("idVeterinario=6")));
});

test("precarga y reprograma cita excluyendo la propia; muestra conflictos HTTP 409", async () => {
  const app = setup({ slots: [{ hora: "10:00:00", disponible: true }], putStatus: 409 });
  await tick();
  await app.select("#appointmentsTableBody").children[0].children[8].children[0].listeners.click();
  await tick();
  const form = app.form;
  assert.equal(form.elements.idCliente.value, "1");
  assert.equal(form.elements.idMascota.value, "2");
  assert.equal(form.elements.idServicio.value, "4");
  assert.equal(form.elements.idVeterinario.value, "3");
  assert.ok(app.requests.some((item) => item.url.includes("idCita=7")));
  form.elements.fecha.value = "2027-01-16";
  await form.elements.fecha.listeners.change();
  form.elements.hora.value = "10:00";
  await form.listeners.submit({ preventDefault() {} });
  const update = app.requests.find((item) => item.options.method === "PUT");
  assert.ok(update);
  assert.equal(JSON.parse(update.options.body).fecha, "2027-01-16");
  assert.match(app.select("#appointmentsFeedback").textContent, /disponibilidad cambió/i);
  assert.equal(app.confirmations.length, 1);
});

test("acción cancelar mantiene confirmación y usa la cancelación lógica", async () => {
  const app = setup();
  await tick();
  const row = app.select("#appointmentsTableBody").children[0];
  const buttons = row.children[8].children;
  assert.equal(buttons[1].textContent, "Cancelar");
  await buttons[1].listeners.click();
  assert.match(app.confirmations[0], /cancelar la cita #7/i);
  assert.ok(app.requests.some((item) => item.url.endsWith("/citas/7") && item.options.method === "DELETE"));
  assert.match(app.select("#appointmentsFeedback").textContent, /se conservó en el historial/i);
});
