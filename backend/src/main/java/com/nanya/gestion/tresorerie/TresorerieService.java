package com.nanya.gestion.tresorerie;

import com.nanya.gestion.common.ApiException;
import com.nanya.gestion.common.Periode;
import com.nanya.gestion.compta.ComptaService;
import com.nanya.gestion.compta.CompteComptableRepository;
import com.nanya.gestion.compta.EcritureDtos.LigneRequest;
import com.nanya.gestion.compta.JournalCode;
import com.nanya.gestion.justificatif.JustificatifRef;
import com.nanya.gestion.justificatif.JustificatifService;
import com.nanya.gestion.justificatif.PieceJointe;
import com.nanya.gestion.parametre.ParametreService;
import com.nanya.gestion.tresorerie.MouvementTresorerie.CompteTresorerie;
import com.nanya.gestion.tresorerie.MouvementTresorerie.Sens;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TresorerieService {

    public static final String SOURCE = "TRESORERIE";

    private final MouvementTresorerieRepository repo;
    private final ComptaService comptaService;
    private final CompteComptableRepository compteRepo;
    private final ParametreService parametres;
    private final JustificatifService justificatifs;

    public record MouvementRequest(@NotNull(message = "Date obligatoire") LocalDate dateMouvement,
                                   @NotNull(message = "Compte obligatoire") CompteTresorerie compte,
                                   @NotNull(message = "Sens obligatoire") Sens sens,
                                   @NotNull @Positive(message = "Le montant doit être positif") BigDecimal montant,
                                   @NotBlank(message = "Libellé obligatoire") String libelle,
                                   @NotBlank(message = "Compte de contrepartie obligatoire") String compteContrepartie,
                                   String tiers, String reference, JustificatifRef justificatif) {
        public MouvementRequest(LocalDate dateMouvement, CompteTresorerie compte, Sens sens, BigDecimal montant,
                                String libelle, String compteContrepartie, String tiers, String reference) {
            this(dateMouvement, compte, sens, montant, libelle, compteContrepartie, tiers, reference, null);
        }
    }

    public record MouvementDto(Long id, LocalDate dateMouvement, CompteTresorerie compte, Sens sens,
                               BigDecimal montant, String libelle, String compteContrepartie,
                               String compteContrepartieLibelle, String tiers, String reference, String source,
                               Long sourceId, BigDecimal soldeApres, JustificatifRef justificatif,
                               String createdBy) {
    }

    public record Journal(CompteTresorerie compte, BigDecimal soldeInitial, BigDecimal totalEntrees,
                          BigDecimal totalSorties, BigDecimal soldeFinal, List<MouvementDto> mouvements) {
    }

    public record Soldes(BigDecimal caisse, BigDecimal banque, BigDecimal total) {
    }

    @Transactional(readOnly = true)
    public Journal journal(CompteTresorerie compte, Periode p) {
        var libelles = comptaService.libellesComptes();
        BigDecimal solde = soldeAvant(compte, p.debut());
        BigDecimal initial = solde;
        BigDecimal in = BigDecimal.ZERO;
        BigDecimal out = BigDecimal.ZERO;
        List<MouvementDto> rows = new ArrayList<>();
        for (MouvementTresorerie m : repo.search(p.debut(), p.fin(), compte)) {
            if (m.getSens() == Sens.ENTREE) {
                solde = solde.add(m.getMontant());
                in = in.add(m.getMontant());
            } else {
                solde = solde.subtract(m.getMontant());
                out = out.add(m.getMontant());
            }
            rows.add(toDto(m, libelles.getOrDefault(m.getCompteContrepartie(), ""), solde));
        }
        return new Journal(compte, initial, in, out, solde, rows);
    }

    @Transactional(readOnly = true)
    public Soldes soldes() {
        LocalDate demain = LocalDate.now().plusDays(1);
        BigDecimal c = soldeAvant(CompteTresorerie.CAISSE, demain);
        BigDecimal b = soldeAvant(CompteTresorerie.BANQUE, demain);
        return new Soldes(c, b, c.add(b));
    }

    private BigDecimal soldeAvant(CompteTresorerie compte, LocalDate date) {
        String cle = compte == CompteTresorerie.CAISSE ? ParametreService.SOLDE_INITIAL_CAISSE
                : ParametreService.SOLDE_INITIAL_BANQUE;
        return parametres.getDecimal(cle).add(repo.soldeAvant(compte, date));
    }

    @Transactional
    public MouvementDto create(MouvementRequest req) {
        MouvementTresorerie m = new MouvementTresorerie();
        apply(m, req);
        m = repo.save(m);
        post(m);
        return toDto(m, null, null);
    }

    @Transactional
    public MouvementDto update(Long id, MouvementRequest req) {
        MouvementTresorerie m = findManuel(id);
        apply(m, req);
        post(m);
        return toDto(m, null, null);
    }

    @Transactional
    public void delete(Long id) {
        MouvementTresorerie m = findManuel(id);
        comptaService.deleteAuto(SOURCE, m.getId());
        repo.delete(m);
    }

    /**
     * Enregistre (ou met à jour) un mouvement généré par un autre module : versement à l'usine, avance, paie...
     */
    @Transactional
    public MouvementTresorerie upsertAuto(String source, Long sourceId, MouvementRequest req) {
        MouvementTresorerie m = repo.findFirstBySourceAndSourceId(source, sourceId).orElseGet(MouvementTresorerie::new);
        m.setSource(source);
        m.setSourceId(sourceId);
        apply(m, req);
        m = repo.save(m);
        post(m);
        return m;
    }

    @Transactional
    public void deleteAuto(String source, Long sourceId) {
        repo.findFirstBySourceAndSourceId(source, sourceId).ifPresent(m -> {
            comptaService.deleteAuto(SOURCE, m.getId());
            repo.delete(m);
        });
    }

    private MouvementTresorerie findManuel(Long id) {
        MouvementTresorerie m = repo.findById(id).orElseThrow(() -> ApiException.notFound("Mouvement"));
        if (!"MANUEL".equals(m.getSource())) {
            throw ApiException.badRequest("Ce mouvement provient du module " + m.getSource()
                    + " : modifiez l'opération d'origine.");
        }
        return m;
    }

    private void apply(MouvementTresorerie m, MouvementRequest req) {
        if (!compteRepo.existsByNumero(req.compteContrepartie())) {
            throw ApiException.badRequest("Le compte " + req.compteContrepartie() + " n'existe pas dans le plan comptable");
        }
        m.setDateMouvement(req.dateMouvement());
        m.setCompte(req.compte());
        m.setSens(req.sens());
        m.setMontant(req.montant());
        m.setLibelle(req.libelle().trim());
        m.setCompteContrepartie(req.compteContrepartie());
        m.setTiers(req.tiers());
        m.setReference(req.reference());
        m.setJustificatif(justificatifs.pieceJointe(req.justificatif()));
    }

    /** Génère l'écriture comptable du mouvement dans le journal de caisse ou de banque. */
    private void post(MouvementTresorerie m) {
        String tresor = m.getCompte().getCompteComptable();
        boolean entree = m.getSens() == Sens.ENTREE;
        List<LigneRequest> lignes = List.of(
                new LigneRequest(tresor, m.getLibelle(), entree ? m.getMontant() : null, entree ? null : m.getMontant()),
                new LigneRequest(m.getCompteContrepartie(), m.getLibelle(), entree ? null : m.getMontant(),
                        entree ? m.getMontant() : null));
        JournalCode journal = m.getCompte() == CompteTresorerie.CAISSE ? JournalCode.CAISSE : JournalCode.BANQUE;
        comptaService.postAuto(SOURCE, m.getId(), m.getDateMouvement(), journal, m.getReference(), m.getLibelle(), lignes);
    }

    private MouvementDto toDto(MouvementTresorerie m, String contrepartieLibelle, BigDecimal soldeApres) {
        return new MouvementDto(m.getId(), m.getDateMouvement(), m.getCompte(), m.getSens(), m.getMontant(),
                m.getLibelle(), m.getCompteContrepartie(), contrepartieLibelle, m.getTiers(), m.getReference(),
                m.getSource(), m.getSourceId(), soldeApres, PieceJointe.ref(m.getJustificatif()), m.getCreatedBy());
    }
}
