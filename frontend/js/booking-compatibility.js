/* Explicit service-to-specialty rules used by the booking flow. */
const normalizeBookingCompatibilityValue = (value) => String(value || "").normalize("NFD")
  .replace(/[\u0300-\u036f]/g, "").trim().toLocaleLowerCase("es");

const bookingCompatibilityRules = Object.freeze({
  "consulta general": ["medicina general"],
  "control preventivo": ["medicina general"],
  vacunacion: ["medicina general"],
  desparasitacion: ["medicina general"],
  "consulta dermatologica": ["dermatologia", "dermatologia veterinaria"],
  cardiologia: ["cardiologia veterinaria"]
});

const compatibleBookingVeterinarians = (serviceName, veterinarians) => {
  const allowed = bookingCompatibilityRules[normalizeBookingCompatibilityValue(serviceName)] || [];
  return (veterinarians || []).filter((veterinarian) =>
    allowed.includes(normalizeBookingCompatibilityValue(veterinarian.especialidad)));
};

const bookingCompatibility = Object.freeze({
  rules: bookingCompatibilityRules,
  normalize: normalizeBookingCompatibilityValue,
  compatibleVeterinarians: compatibleBookingVeterinarians
});

if (typeof window !== "undefined") window.VitaVetBookingCompatibility = bookingCompatibility;
if (typeof module !== "undefined") module.exports = bookingCompatibility;
