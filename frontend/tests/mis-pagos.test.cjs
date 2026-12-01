const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const read = (relative) => fs.readFileSync(path.join(__dirname, "..", relative), "utf8");

test("Mis pagos muestra datos de cita, mascota, importe, método y estados con etiquetas propias", () => {
  const html = read("pages/pagos.html");
  const script = read("js/pagos-cliente.js");
  for (const label of ["Mis pagos", "Pagos registrados"]) assert.ok(html.includes(label));
  assert.ok(script.includes("Descargar constancia PDF"));
  for (const label of ["Mascota", "Servicio", "Fecha de la cita", "Fecha del pago", "Método", "Importe"]) {
    assert.ok(script.includes(`"${label}"`));
  }
  for (const status of ["Pendiente", "Pendiente de verificación", "Verificado", "Rechazado"]) {
    assert.ok(script.includes(`"${status}"`));
  }
  assert.match(script, /Aún no tienes pagos registrados/);
});

test("Mis pagos usa los recursos autenticados del cliente y descarga PDF sin rutas físicas", () => {
  const script = read("js/pagos-cliente.js");
  assert.match(script, /user\.rol !== "CLIENTE"/);
  assert.match(script, /json\("\/pagos"\)/);
  assert.match(script, /json\("\/citas"\)/);
  assert.match(script, /Authorization: `Bearer \$\{token\}`/);
  assert.match(script, /cache: "no-store"/);
  assert.match(script, /`\/pagos\/\$\{encodeURIComponent\(payment\.idPago\)\}\/pdf`/);
  assert.doesNotMatch(script, /comprobanteRef\s*\)|file:\/\/|[A-Z]:\\\\/);
});

test("pago pendiente de una cita programada mantiene su continuación con el texto actualizado", () => {
  const payments = read("js/pagos-cliente.js");
  const booking = read("js/booking-state.js");
  assert.match(payments, /Continuar con Yape, Plin o tarjeta/);
  assert.match(payments, /String\(payment\.modalidad\)\.toLowerCase\(\) === "online"/);
  assert.match(booking, /String\(payment\.modalidad\)\.toLowerCase\(\) === "online"/);
  assert.match(payments, /registro-pago\.html\?idCita=/);
  assert.match(payments, /citaStatus === "PROGRAMADA"/);
  assert.match(booking, /resumePaymentForAppointment/);
  assert.match(booking, /requestBookingApi\(token, `\/citas\/\$\{encodeURIComponent\(paymentResumeId\)\}`\)/);
  assert.match(booking, /unconfiguredPending/);
  assert.match(booking, /requestBookingMultipart\(token, "\/pagos\/registrar", paymentForm\)/);
});
