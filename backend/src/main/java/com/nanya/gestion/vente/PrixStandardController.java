package com.nanya.gestion.vente;

import com.nanya.gestion.common.CrudController;
import com.nanya.gestion.security.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ventes/prix-standard")
@RequiredArgsConstructor
public class PrixStandardController extends CrudController<PrixStandard> {

    private static final Role[] WRITERS = {Role.ADMIN, Role.CAISSIERE, Role.LOGISTICIEN, Role.COMPTABLE};

    private final PrixStandardRepository repo;

    @Override
    protected JpaRepository<PrixStandard, Long> repo() {
        return repo;
    }

    @Override
    protected String label() {
        return "Prix standard";
    }

    @Override
    protected Role[] writers() {
        return WRITERS;
    }

    @Override
    protected Sort sort() {
        return Sort.by(Sort.Direction.DESC, "dateEffet").and(Sort.by("region"));
    }

    @Override
    protected void beforeSave(PrixStandard p, boolean creation) {
        if (p.getRegion() != null && p.getRegion().isBlank()) {
            p.setRegion(null);
        } else if (p.getRegion() != null) {
            p.setRegion(p.getRegion().trim());
        }
    }
}
