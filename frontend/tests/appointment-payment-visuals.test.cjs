const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.join(__dirname, "..");
const read = (file) => fs.readFileSync(path.join(root, file), "utf8");

test("CANCELADA usa la clase roja y PROGRAMADA conserva la clase existente", () => {
  const appointments = read("js/appointments.js");
  const styles = read("css/components.css");
  assert.match(appointments, /status === "CANCELADA" \? "cancelled"/);
  assert.match(appointments, /\["PROGRAMADA", "CONFIRMADA"\]\.includes\(status\) \? "scheduled"/);
  assert.match(styles, /\.cancelled\s*\{[^}]*background-color:\s*#fee2e2;[^}]*color:\s*#b91c1c;[^}]*border:\s*1px solid #fecaca;[^}]*box-shadow:\s*0 2px 8px rgba\(220, 38, 38, 0\.12\);/s);
  assert.match(styles, /\.scheduled\s*\{\s*background-color:\s*#eef7ff;\s*color:\s*#2d6f9d;/);
});

test("la vista previa del comprobante permanece oculta hasta cargar la imagen protegida", () => {
  const adminHtml = read("pages/admin.html");
  const script = read("js/admin-pagos.js");
  const styles = read("css/admin.css");
  assert.doesNotMatch(adminHtml, /<img[^>]*alt=["']Comprobante del pago/i);
  assert.match(script, /image\.className = "admin-payment-proof-preview"/);
  assert.match(script, /image\.hidden = true/);
  assert.match(script, /proofButton\.textContent = "Ver comprobante"/);
  assert.match(script, /\/api\/pagos\/\$\{encodeURIComponent\(payment\.idPago\)\}\/comprobante/);
  assert.match(script, /headers:\s*\{\s*Authorization:\s*`Bearer \$\{token\}`\s*\}/);
  assert.match(script, /image\.src = URL\.createObjectURL\(await response\.blob\(\)\)/);
  assert.match(styles, /\.admin-payment-proof-preview\[hidden\]\s*\{\s*display:\s*none !important;/);
});
