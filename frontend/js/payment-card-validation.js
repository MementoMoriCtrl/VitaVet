const VitaVetCardValidation = (() => {
  const isValidNumber = (value) => {
    const digits = String(value || "").replace(/\s+/g, "");
    if (!/^\d{13,19}$/.test(digits)) return false;
    let sum = 0;
    let doubleDigit = false;
    for (let index = digits.length - 1; index >= 0; index -= 1) {
      let digit = Number(digits[index]);
      if (doubleDigit) {
        digit *= 2;
        if (digit > 9) digit -= 9;
      }
      sum += digit;
      doubleDigit = !doubleDigit;
    }
    return sum % 10 === 0;
  };

  const isValidExpiry = (value, now = new Date()) => {
    const match = /^(0[1-9]|1[0-2])\/(\d{2})$/.exec(String(value || "").trim());
    if (!match) return false;
    const month = Number(match[1]);
    const year = 2000 + Number(match[2]);
    return year > now.getFullYear() || (year === now.getFullYear() && month >= now.getMonth() + 1);
  };

  const validate = ({ number, holder, expiry, cvv }, now = new Date()) => {
    const errors = [];
    if (!isValidNumber(number)) errors.push({ field: "cardNumber", message: "Ingresa un número de tarjeta válido." });
    const normalizedHolder = String(holder || "").trim();
    if (normalizedHolder.length < 2 || normalizedHolder.length > 80
      || !/^[\p{L}\p{M}][\p{L}\p{M} .'-]+$/u.test(normalizedHolder)) {
      errors.push({ field: "cardHolder", message: "Ingresa el nombre del titular tal como aparece en la tarjeta." });
    }
    if (!isValidExpiry(expiry, now)) errors.push({ field: "cardExpiry", message: "Ingresa una fecha válida y vigente en formato MM/AA." });
    if (!/^\d{3,4}$/.test(String(cvv || "").trim())) errors.push({ field: "cardCvv", message: "Ingresa un CVV de 3 o 4 dígitos." });
    return errors;
  };

  return Object.freeze({ isValidNumber, isValidExpiry, validate });
})();

if (typeof window !== "undefined") window.VitaVetCardValidation = VitaVetCardValidation;
if (typeof module !== "undefined" && module.exports) module.exports = VitaVetCardValidation;
