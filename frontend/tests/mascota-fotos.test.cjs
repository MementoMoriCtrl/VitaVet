const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const root = path.join(__dirname, "..");
const helperSource = fs.readFileSync(path.join(root, "js/mascota-fotos.js"), "utf8");

function loadPhotoHelper(fetch) {
  const window = {};
  const sessionStorage = { getItem: (key) => key === "vitaVetToken" ? "client-jwt" : null };
  const objectUrls = {
    createObjectURL: () => "blob:private-pet-photo",
    revokeObjectURL: () => {}
  };
  vm.runInNewContext(helperSource, vm.createContext({ window, sessionStorage, fetch, URL: objectUrls }));
  return window.VitaVetPetPhotos;
}

test("la fotografía privada se descarga con token y solo se asigna como blob local", async () => {
  let requestedUrl = "";
  let requestedOptions;
  const helper = loadPhotoHelper(async (url, options) => {
    requestedUrl = url;
    requestedOptions = options;
    return { ok: true, blob: async () => ({ type: "image/png" }) };
  });
  const image = { src: "", alt: "" };

  await helper.setImage(image, "/api/mascotas/21/foto", "fallback.jpg", "Luna");

  assert.equal(requestedUrl, "http://localhost:8080/api/mascotas/21/foto");
  assert.equal(requestedOptions.headers.Authorization, "Bearer client-jwt");
  assert.equal(requestedOptions.cache, "no-store");
  assert.equal(image.src, "blob:private-pet-photo");
  assert.equal(image.alt, "Luna");
});

test("si no hay fotografía o el endpoint no la autoriza, mantiene la imagen predeterminada", async () => {
  let requests = 0;
  const helper = loadPhotoHelper(async () => {
    requests += 1;
    return { ok: false, blob: async () => ({ type: "image/png" }) };
  });
  const image = { src: "", alt: "" };

  await helper.setImage(image, "", "fallback.jpg", "Luna");
  assert.equal(requests, 0);
  assert.equal(image.src, "fallback.jpg");
  await helper.setImage(image, "/api/mascotas/22/foto", "fallback.jpg", "Luna");
  assert.equal(requests, 1);
  assert.equal(image.src, "fallback.jpg");
});

test("las tarjetas del dashboard y la próxima cita consumen la referencia protegida", () => {
  const dashboard = fs.readFileSync(path.join(root, "js/dashboard.js"), "utf8");
  const appointments = fs.readFileSync(path.join(root, "js/appointments.js"), "utf8");
  assert.match(dashboard, /setImage\(image, mascota\.fotoUrl/);
  assert.match(appointments, /petPhotoUrl: pet\?\.fotoUrl/);
  assert.match(appointments, /setImage\(image, upcoming\.petPhotoUrl/);
});
