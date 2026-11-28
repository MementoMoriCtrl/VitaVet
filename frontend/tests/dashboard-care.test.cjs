const test = require("node:test");
const assert = require("node:assert/strict");
const { buildUpcomingCare } = require("../js/upcoming-care.js");

test("solo muestra cuidados futuros de mascotas del cliente y evita duplicados", () => {
  const pets = [
    { idMascota: 21, nombre: "Test Mascota" },
    { idMascota: 22, nombre: "Luna" },
  ];
  const services = [
    { idServicio: 1, nombre: "Vacunación" },
    { idServicio: 2, nombre: "Desparasitación" },
  ];
  const appointments = [
    { idCita: 31, idMascota: 21, idServicio: 1, fecha: "2027-01-15", hora: "10:00:00", estado: "Programada" },
    { idCita: 32, idMascota: 22, idServicio: 2, fecha: "2027-02-15", hora: "11:00:00", estado: "PROGRAMADA" },
    { idCita: 33, idMascota: 99, idServicio: 1, fecha: "2027-03-15", hora: "12:00:00", estado: "Programada" },
    { idCita: 34, idMascota: 21, idServicio: 1, fecha: "2026-11-27", hora: "10:00:00", estado: "Programada" },
    { idCita: 35, idMascota: 21, idServicio: 2, fecha: "2027-01-10", hora: "09:00:00", estado: "Cancelada" },
    { idCita: 36, idMascota: 21, idServicio: 1, fecha: "2027-01-15", hora: "10:00:00", estado: "Programada" },
  ];

  const care = buildUpcomingCare(appointments, pets, services, "2026-11-28");

  assert.deepEqual(care.map(({ idCita }) => idCita), [31, 32]);
  assert.ok(care.every(({ idMascota }) => idMascota !== 99));
  assert.ok(care.every(({ idMascota, mascota }) => pets.some((pet) => pet.idMascota === idMascota && pet === mascota)));
  assert.ok(care.every(({ mascota }) => mascota.nombre !== "Snow"));
  assert.equal(new Set(care.map(({ idMascota, servicio, fecha, hora }) =>
    `${idMascota}|${servicio.idServicio}|${fecha}|${hora}`)).size, care.length);
});

test("devuelve una lista vacía si solo hay citas ajenas o pasadas", () => {
  const appointments = [
    { idCita: 1, idMascota: 99, idServicio: 1, fecha: "2027-01-01", estado: "Programada" },
    { idCita: 2, idMascota: 21, idServicio: 1, fecha: "2026-11-27", estado: "Programada" },
  ];
  assert.deepEqual(buildUpcomingCare(appointments, [{ idMascota: 21, nombre: "Test Mascota" }],
    [{ idServicio: 1, nombre: "Vacunación" }], "2026-11-28"), []);
});
