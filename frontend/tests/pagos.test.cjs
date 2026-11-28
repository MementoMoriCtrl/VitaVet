const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const read = (relative) => fs.readFileSync(path.join(__dirname, "..", relative), "utf8");

test("paso de pago ofrece cuatro métodos, tarjeta local y QR informativo dinámico", () => {
  const html = read("pages/registro-pago.html");
  const booking = read("js/booking-state.js");
  assert.match(html, /data-payment-method="yape"/);
  assert.match(html, /data-payment-method="plin"/);
  assert.match(html, /data-payment-method="tarjeta"/);
  assert.match(html, /value="clinic"/);
  assert.match(html, /id="paymentOperation"/);
  assert.match(html, /id="paymentProof"/);
  assert.match(html, /id="cardNumber"/);
  assert.match(html, /id="cardHolder"/);
  assert.match(html, /id="cardExpiry"/);
  assert.match(html, /id="cardCvv"/);
  assert.match(html, /id="paymentQrCanvas"/);
  assert.match(html, /id="paymentReference"/);
  assert.match(html, /\.\.\/js\/vendor\/qrcode-1\.5\.0\.js/);
  assert.match(booking, /VITAVET \| REFERENCIA DE PAGO \| METODO=\$\{methodLabel\}/);
  assert.match(booking, /IMPORTE=PEN \$\{amountText\}/);
  assert.match(booking, /REFERENCIA=\$\{reference\}/);
  assert.match(booking, /paymentReferenceFor === reservationKey/);
  assert.match(booking, /paymentState\.servicePrice/);
  assert.match(booking, /QRCode\.toCanvas\(paymentQrCanvas, qrText/);
  assert.match(booking, /\/pagos\/qr\//);
  assert.match(html, /datos solo se validan en esta página y no se envían ni se guardan/);
  assert.doesNotMatch(html, /QR demostrativo|Pago de prueba|Simulación de pago|NO ES UNA TRANSFERENCIA REAL/i);
  assert.doesNotMatch(booking, /paymentForm\.append\("(?:cardNumber|cardHolder|cardExpiry|cardCvv|cvv|pan)"/i);
});

test("reserva registra pagos vía endpoint multipart sin confiar importe del navegador", () => {
  const booking = read("js/booking-state.js");
  assert.match(booking, /requestBookingMultipart\(token, "\/pagos\/registrar", paymentForm\)/);
  assert.match(booking, /paymentForm\.append\("comprobante"/);
  assert.match(booking, /paymentForm\.append\("numeroOperacion"/);
  assert.doesNotMatch(booking, /paymentForm\.append\("monto"/);
  assert.doesNotMatch(booking, /paymentForm\.append\("(?:cardNumber|cardHolder|cardExpiry|cardCvv|cvv|pan)"/i);
  assert.match(booking, /paymentType === "clinic" \? "presencial" : "online"/);
  assert.match(booking, /paymentType !== "clinic" && !cardPayment/);
  assert.match(booking, /"Registrar cita y pago pendiente de verificación"/);
  assert.match(booking, /"Registrar cita y pago pendiente"/);
});

test("administración dispone de revisión, motivo de rechazo, vista protegida y PDF", () => {
  const admin = read("js/admin-pagos.js");
  assert.match(admin, /\/verificacion/);
  assert.match(admin, /VERIFICADO/);
  assert.match(admin, /RECHAZADO/);
  assert.match(admin, /prompt\("Indica el motivo del rechazo/);
  assert.match(admin, /\/comprobante`/);
  assert.match(admin, /download\(payment\.idPago, "pdf"/);
});

test("comprobante y constancia del cliente se descargan con token, no como rutas públicas", () => {
  const appointments = read("js/appointments.js");
  assert.match(appointments, /\/pagos\/\$\{encodeURIComponent\(payment\.idPago\)\}\/comprobante/);
  assert.match(appointments, /\/pagos\/\$\{encodeURIComponent\(payment\.idPago\)\}\/pdf/);
  assert.match(appointments, /headers: authHeaders\(\), cache: "no-store"/);
});

test("confirmación descarga el PDF actual mediante el ID de pago real y el token", () => {
  const html = read("pages/registro-confirmacion.html");
  const booking = read("js/booking-state.js");
  assert.match(html, /Comprobante de pago/);
  assert.match(html, /id="downloadPaymentPdfButton"/);
  assert.match(booking, /\/pagos\/\$\{encodeURIComponent\(payment\.idPago\)\}\/pdf/);
  assert.match(booking, /Authorization: `Bearer \$\{token\}`/);
  assert.match(booking, /blob\.type\.toLowerCase\(\)\.includes\("application\/pdf"\)/);
  assert.match(booking, /Descargar constancia de reserva/);
  assert.match(booking, /Descargar constancia de pago/);
  assert.match(booking, /estado de cita/);
  assert.match(booking, /status === "PROGRAMADA" \? "scheduled"/);
  assert.match(booking, /status === "COMPLETADA" \? "completed"/);
  assert.match(booking, /status === "CANCELADA" \? "cancelled"/);
  assert.match(booking, /numero de operacion/);
  assert.match(booking, /PENDIENTE_VERIFICACION: "Pendiente de verificación"/);
  assert.match(booking, /payment\.comprobanteRef && normalizedPaymentState === "PENDIENTE"/);
  assert.match(booking, /no se procesó ningún cobro/);
});

test("PagoPdfService distingue constancia de reserva presencial de constancia de pago online", () => {
  const pdf = fs.readFileSync(path.join(__dirname, "../../backend-java/src/main/java/com/vitavet/backend/service/PagoPdfService.java"), "utf8");
  assert.match(pdf, /reservationCertificate \? "CONSTANCIA DE RESERVA" : "CONSTANCIA DE PAGO"/);
  assert.match(pdf, /VV-RES-%06d/);
  assert.match(pdf, /PAGO PRESENCIAL PENDIENTE\. Esta constancia no acredita un pago realizado\./);
  assert.match(pdf, /"Modalidad: " \+ modalityLabel\(pago\.getModalidad\(\)\)/);
});

test("tarjeta valida los campos en el navegador sin mandar valores", () => {
  const validation = require("../js/payment-card-validation.js");
  const now = new Date(2026, 10, 1);
  assert.deepEqual(validation.validate({
    number: "4111 1111 1111 1111", holder: "Sofia Perez", expiry: "12/30", cvv: "123"
  }, now), []);
  assert.ok(validation.validate({ number: "1234", holder: "", expiry: "01/20", cvv: "1" }, now).length >= 4);
  assert.equal(validation.isValidNumber("4111111111111111"), true);
  assert.equal(validation.isValidNumber("4111111111111112"), false);
});
