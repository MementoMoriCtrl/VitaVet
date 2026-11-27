package com.vitavet.backend;

import static org.junit.jupiter.api.Assertions.*;

import com.vitavet.backend.repository.CitaRepository;
import com.vitavet.backend.repository.PagoRepository;
import com.vitavet.backend.repository.ServicioRepository;
import com.vitavet.backend.repository.VeterinarioRepository;
import com.vitavet.backend.repository.OpcionCatalogoRepository;
import com.vitavet.backend.model.Cita;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;
import java.util.stream.Collectors;

@SpringBootTest
class BackendApplicationTests {

	@Autowired
	private CitaRepository citaRepository;

	@Autowired
	private PagoRepository pagoRepository;

	@Autowired
	private ServicioRepository servicioRepository;

	@Autowired
	private VeterinarioRepository veterinarioRepository;

	@Autowired
	private OpcionCatalogoRepository opcionCatalogoRepository;

	@Test
	void contextLoads() {
	}

	@Test
	void ownerQueriesRunWithoutChangingDatabaseData() {
		int nonexistentUserId = Integer.MIN_VALUE;
		assertTrue(citaRepository.findAllByUsuarioId(nonexistentUserId).isEmpty());
		assertTrue(citaRepository.findByIdCitaAndUsuarioId(nonexistentUserId, nonexistentUserId).isEmpty());
		assertTrue(pagoRepository.findAllByUsuarioId(nonexistentUserId).isEmpty());
		assertTrue(pagoRepository.findByIdPagoAndUsuarioId(nonexistentUserId, nonexistentUserId).isEmpty());
	}

	@Test
	void realVitavetCatalogsAndScheduledIntervalsAreReadableWithoutWrites() {
		assertEquals(6, servicioRepository.count());
		assertTrue(java.util.List.of(4L, 10L).contains(veterinarioRepository.count()));
		assertEquals(24, opcionCatalogoRepository.count());

		var appointments = citaRepository.findAll();
		assertEquals(7, appointments.size());
		Map<String, Long> scheduledByVeterinarianAndDate = appointments.stream()
				.filter(cita -> "PROGRAMADA".equalsIgnoreCase(cita.getEstado()))
				.collect(Collectors.groupingBy(cita -> cita.getIdVeterinario() + ":" + cita.getFecha(), Collectors.counting()));
		for (Cita cita : appointments) {
			String key = cita.getIdVeterinario() + ":" + cita.getFecha();
			var intervals = citaRepository.findIntervalosProgramados(cita.getIdVeterinario(), cita.getFecha(), null);
			assertEquals(scheduledByVeterinarianAndDate.getOrDefault(key, 0L), (long) intervals.size());
			if ("PROGRAMADA".equalsIgnoreCase(cita.getEstado())) {
				assertTrue(intervals.stream().anyMatch(interval -> cita.getHora().equals(interval.getHoraInicio())));
			}
		}
	}

}
