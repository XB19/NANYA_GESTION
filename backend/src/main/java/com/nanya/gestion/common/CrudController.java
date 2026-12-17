package com.nanya.gestion.common;

import com.nanya.gestion.security.Role;
import jakarta.validation.Valid;
import org.springframework.beans.BeanUtils;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * CRUD générique pour les entités "plates" (référentiels) : lecture pour tout utilisateur connecté,
 * écriture réservée aux rôles retournés par {@link #writers()}.
 */
public abstract class CrudController<E extends BaseEntity> {

    private static final String[] IGNORED = {"id", "uuid", "createdAt", "updatedAt", "createdBy", "updatedBy"};

    protected abstract JpaRepository<E, Long> repo();

    protected abstract String label();

    protected abstract Role[] writers();

    protected Sort sort() {
        return Sort.by(Sort.Direction.DESC, "id");
    }

    /** Point d'extension : contrôles métier avant enregistrement. */
    protected void beforeSave(E entity, boolean creation) {
    }

    @GetMapping
    public List<E> list() {
        return repo().findAll(sort());
    }

    @GetMapping("/{id}")
    public E get(@PathVariable Long id) {
        return find(id);
    }

    @PostMapping
    @Transactional
    public E create(@Valid @RequestBody E body) {
        checkWrite();
        body.setId(null);
        body.setUuid(null);
        beforeSave(body, true);
        return repo().save(body);
    }

    @PutMapping("/{id}")
    @Transactional
    public E update(@PathVariable Long id, @Valid @RequestBody E body) {
        checkWrite();
        E existing = find(id);
        BeanUtils.copyProperties(body, existing, IGNORED);
        beforeSave(existing, false);
        return repo().save(existing);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public void delete(@PathVariable Long id) {
        checkWrite();
        repo().delete(find(id));
        repo().flush();
    }

    protected E find(Long id) {
        return repo().findById(id).orElseThrow(() -> ApiException.notFound(label()));
    }

    protected void checkWrite() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        Set<String> allowed = Arrays.stream(writers()).map(r -> "ROLE_" + r.name()).collect(Collectors.toSet());
        allowed.add("ROLE_ADMIN");
        boolean ok = auth != null && auth.getAuthorities().stream().anyMatch(a -> allowed.contains(a.getAuthority()));
        if (!ok) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Vous n'avez pas les droits pour cette action");
        }
    }
}
