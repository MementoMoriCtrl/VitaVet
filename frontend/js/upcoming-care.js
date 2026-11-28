((root) => {
  const buildUpcomingCare = (appointments, pets, services, today) => {
    const petById = new Map((Array.isArray(pets) ? pets : [])
      .filter((pet) => Number.isInteger(Number(pet?.idMascota)) && Number(pet.idMascota) > 0)
      .map((pet) => [Number(pet.idMascota), pet]));
    const serviceById = new Map((Array.isArray(services) ? services : [])
      .filter((service) => Number.isInteger(Number(service?.idServicio)) && Number(service.idServicio) > 0)
      .map((service) => [Number(service.idServicio), service]));
    const seenAppointments = new Set();
    const seenScheduleKeys = new Set();

    return (Array.isArray(appointments) ? appointments : [])
      .filter((appointment) => {
        const petId = Number(appointment?.idMascota);
        const serviceId = Number(appointment?.idServicio);
        const date = String(appointment?.fecha || "");
        const time = String(appointment?.hora || "");
        if (!petById.has(petId) || !serviceById.has(serviceId)) return false;
        if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || date < today) return false;
        if (String(appointment.estado || "").trim().toLocaleUpperCase("es") !== "PROGRAMADA") return false;
        const appointmentId = Number(appointment.idCita);
        if (!Number.isInteger(appointmentId) || appointmentId <= 0 || seenAppointments.has(appointmentId)) return false;
        const scheduleKey = `${petId}|${serviceId}|${date}|${time}`;
        if (seenScheduleKeys.has(scheduleKey)) return false;
        seenAppointments.add(appointmentId);
        seenScheduleKeys.add(scheduleKey);
        return true;
      })
      .map((appointment) => ({
        idCita: Number(appointment.idCita),
        idMascota: Number(appointment.idMascota),
        mascota: petById.get(Number(appointment.idMascota)),
        servicio: serviceById.get(Number(appointment.idServicio)),
        fecha: String(appointment.fecha),
        hora: String(appointment.hora || "")
      }))
      .sort((first, second) => first.fecha.localeCompare(second.fecha) || first.hora.localeCompare(second.hora));
  };

  const api = { buildUpcomingCare };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  if (root) root.VitaVetUpcomingCare = api;
})(typeof globalThis === "undefined" ? this : globalThis);
