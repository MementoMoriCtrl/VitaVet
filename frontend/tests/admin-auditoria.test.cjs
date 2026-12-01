const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "../..");
const html = fs.readFileSync(path.join(root, "frontend/pages/admin.html"), "utf8");
const script = fs.readFileSync(path.join(root, "frontend/js/admin-auditoria.js"), "utf8");

test("el panel registra el módulo de auditoría y sus controles de consulta", () => {
  assert.match(html, /data-coming-soon="Auditoría"[^>]*>.*?Informes de auditoría/s);
  assert.match(html, /id="adminAuditModule"/);
  for (const id of ["auditFilters", "auditTotal", "auditToday", "auditUsers", "auditFailed", "auditTableBody", "auditDetailDialog", "auditExport"]) {
    assert.ok(html.includes(`id="${id}"`), `falta el control ${id}`);
  }
});

test("la pantalla consulta endpoints protegidos, pagina y escapa el contenido con textContent", () => {
  assert.match(script, /Authorization: `Bearer \$\{token\}`/);
  assert.match(script, /\/estadisticas\?/);
  assert.match(script, /pagina: page, tamano: size/);
  assert.match(script, /\/exportar\/pdf\?/);
  assert.match(script, /\.textContent\s*=/);
  assert.doesNotMatch(script, /\.innerHTML\s*=/);
  assert.match(script, /showModal\(\)/);
});
