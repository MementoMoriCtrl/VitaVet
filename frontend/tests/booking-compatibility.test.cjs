const test = require("node:test");
const assert = require("node:assert/strict");
const compatibility = require("../js/booking-compatibility.js");

const vets = [
  { nombre: "Valeria", especialidad: "Medicina general" },
  { nombre: "Carlos", especialidad: "Medicina interna" },
  { nombre: "Andrea", especialidad: "Dermatología veterinaria" },
  { nombre: "Andrea 2", especialidad: "Dermatología" },
  { nombre: "Sebastián", especialidad: "Cirugía veterinaria" },
  { nombre: "Gabriela", especialidad: "Cardiología veterinaria" }
];

test("servicios generales, preventivos, vacunas y desparasitación usan solo Medicina general", () => {
  for (const service of ["Consulta general", "Control preventivo", "Vacunación", "Desparasitación"]) {
    assert.deepEqual(compatibility.compatibleVeterinarians(service, vets).map((vet) => vet.nombre), ["Valeria"]);
  }
});

test("consulta dermatológica permite las dos especialidades dermatológicas", () => {
  assert.deepEqual(compatibility.compatibleVeterinarians("Consulta dermatológica", vets)
    .map((vet) => vet.nombre), ["Andrea", "Andrea 2"]);
});

test("cardiología muestra cardiología veterinaria y servicios sin regla quedan sin asignación", () => {
  assert.deepEqual(compatibility.compatibleVeterinarians("Cardiología", vets).map((vet) => vet.nombre), ["Gabriela"]);
  assert.deepEqual(compatibility.compatibleVeterinarians("Servicio nuevo", vets), []);
});
