package com.vitavet.backend.service;

import com.vitavet.backend.model.Auditoria;
import com.vitavet.backend.repository.AuditoriaRepository;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Lazy
public class AuditoriaWriter {
    private final AuditoriaRepository repository;
    public AuditoriaWriter(AuditoriaRepository repository) { this.repository = repository; }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void guardar(Auditoria auditoria) { repository.save(auditoria); }
}
