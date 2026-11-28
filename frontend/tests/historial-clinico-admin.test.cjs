const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const read = (file) => fs.readFileSync(path.join(__dirname, "..", file), "utf8");

test("el formulario administrativo valida campos y longitudes del registro clínico", () => {
  const html = read("pages/admin.html");
  for (const [name, length] of [
    ["fechaAtencion", null], ["motivoConsulta", 160], ["veterinario", 120], ["evaluacionGeneral", 500],
    ["observacionesClinicas", 700], ["tratamientoProcedimiento", 500], ["recomendacionesSeguimiento", 500]
  ]) {
    const field = new RegExp(`<[^>]+name="${name}"[^>]*required`);
    assert.match(html, field);
    if (length) assert.match(html, new RegExp(`name="${name}"[^>]*maxlength="${length}"`));
  }
});

test("las atenciones existentes son de solo consulta y el visor no ofrece edición", () => {
  const html = read("pages/admin.html");
  const admin = read("js/admin-mascotas.js");
  const renderer = admin.split("const renderClinicalHistory")[1].split("const loadClinicalHistory")[0];
  assert.doesNotMatch(html, /clinicalRecordEditDialog|Editar atención clínica/);
  assert.doesNotMatch(admin, /openClinicalRecordEdit|clinicalRecordEditDialog/);
  assert.doesNotMatch(renderer, /createElement\("button"\)|Editar/);
  assert.match(html, /id="closeClinicalHistory"[^>]*>Cerrar/);
  assert.match(html, /id="downloadClinicalHistoryPdf"[^>]*>Descargar historial PDF/);
  assert.match(admin, /historial\/pdf/);
});

test("el visor permite registrar una nueva atención con POST y vuelve a cargar el historial", () => {
  const html = read("pages/admin.html");
  const admin = read("js/admin-mascotas.js");
  assert.match(html, /id="newClinicalRecordButton"[^>]*>\+ Registrar nueva atención/);
  assert.match(admin, /newClinicalRecordButton\.addEventListener\("click", \(\) => openClinicalRecordForm\(\)\)/);
  assert.match(admin, /method: "POST"/);
  assert.match(admin, /Nueva atención registrada correctamente\./);
  assert.match(admin, /await loadClinicalHistory\("Nueva atención registrada correctamente\."\)/);
  assert.match(admin, /historial\/pdf/);
});
