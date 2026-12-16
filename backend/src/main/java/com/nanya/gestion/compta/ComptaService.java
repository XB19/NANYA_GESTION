package com.nanya.gestion.compta;

import com.nanya.gestion.common.ApiException;
import com.nanya.gestion.common.Money;
import com.nanya.gestion.common.Periode;
import com.nanya.gestion.compta.EcritureDtos.BalanceLigne;
import com.nanya.gestion.compta.EcritureDtos.EcritureDto;
import com.nanya.gestion.compta.EcritureDtos.EcritureRequest;
import com.nanya.gestion.compta.EcritureDtos.GrandLivre;
import com.nanya.gestion.compta.EcritureDtos.GrandLivreLigne;
import com.nanya.gestion.compta.EcritureDtos.LigneDto;
import com.nanya.gestion.compta.EcritureDtos.LigneRequest;
import com.nanya.gestion.compta.EcritureDtos.Resultat;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ComptaService {

    public static final String MANUEL = "MANUEL";

    private final EcritureRepository ecritureRepo;
    private final LigneEcritureRepository ligneRepo;
    private final CompteComptableRepository compteRepo;

    // ------------------------------------------------------------------ écritures

    @Transactional(readOnly = true)
    public List<EcritureDto> search(Periode p, JournalCode journal) {
        Map<String, String> libelles = libellesComptes();
        return ecritureRepo.search(p.debut(), p.fin(), journal).stream().map(e -> toDto(e, libelles)).toList();
    }

    @Transactional
    public EcritureDto create(EcritureRequest req) {
        Ecriture e = new Ecriture();
        fill(e, req);
        return toDto(ecritureRepo.save(e), libellesComptes());
    }

    @Transactional
    public EcritureDto update(Long id, EcritureRequest req) {
        Ecriture e = findManuelle(id);
        e.getLignes().clear();
        ecritureRepo.flush();
        fill(e, req);
        return toDto(e, libellesComptes());
    }

    @Transactional
    public void delete(Long id) {
        ecritureRepo.delete(findManuelle(id));
    }

    private Ecriture findManuelle(Long id) {
        Ecriture e = ecritureRepo.findById(id).orElseThrow(() -> ApiException.notFound("Écriture"));
        if (!MANUEL.equals(e.getSource())) {
            throw ApiException.badRequest("Cette écriture a été générée automatiquement (" + e.getSource()
                    + ") : modifiez plutôt l'opération d'origine.");
        }
        return e;
    }

    private void fill(Ecriture e, EcritureRequest req) {
        e.setDateEcriture(req.dateEcriture());
        e.setJournal(req.journal());
        e.setNumeroPiece(req.numeroPiece());
        e.setLibelle(req.libelle().trim());
        addLignes(e, req.lignes());
    }

    private void addLignes(Ecriture e, List<LigneRequest> lignes) {
        addLignes(e, lignes, compteRepo::existsByNumero);
    }

    private void addLignes(Ecriture e, List<LigneRequest> lignes, Predicate<String> compteExiste) {
        if (lignes.size() < 2) {
            throw ApiException.badRequest("Une écriture doit comporter au moins deux lignes");
        }
        BigDecimal td = BigDecimal.ZERO;
        BigDecimal tc = BigDecimal.ZERO;
        for (LigneRequest lr : lignes) {
            BigDecimal d = Money.nz(lr.debit());
            BigDecimal c = Money.nz(lr.credit());
            if (d.signum() == 0 && c.signum() == 0) {
                throw ApiException.badRequest("Chaque ligne doit avoir un montant au débit ou au crédit");
            }
            if (d.signum() > 0 && c.signum() > 0) {
                throw ApiException.badRequest("Une ligne ne peut pas être à la fois au débit et au crédit");
            }
            if (!compteExiste.test(lr.compte())) {
                throw ApiException.badRequest("Le compte " + lr.compte() + " n'existe pas dans le plan comptable");
            }
            LigneEcriture l = new LigneEcriture();
            l.setCompte(lr.compte());
            l.setLibelle(lr.libelle() == null || lr.libelle().isBlank() ? e.getLibelle() : lr.libelle());
            l.setDebit(d);
            l.setCredit(c);
            e.addLigne(l);
            td = td.add(d);
            tc = tc.add(c);
        }
        if (td.compareTo(tc) != 0) {
            throw ApiException.badRequest("Écriture déséquilibrée : débit " + td.toPlainString()
                    + " différent du crédit " + tc.toPlainString());
        }
    }

    // ------------------------------------------------------------------ écritures automatiques

    /** Crée ou remplace l'écriture générée par une opération d'un autre module. */
    @Transactional
    public Ecriture postAuto(String source, Long sourceId, LocalDate date, JournalCode journal, String piece,
                             String libelle, List<LigneRequest> lignes) {
        Ecriture e = ecritureRepo.findFirstBySourceAndSourceId(source, sourceId).orElseGet(Ecriture::new);
        if (e.getId() != null) {
            e.getLignes().clear();
            ecritureRepo.flush();
        }
        e.setSource(source);
        e.setSourceId(sourceId);
        e.setDateEcriture(date);
        e.setJournal(journal);
        e.setNumeroPiece(piece);
        e.setLibelle(libelle);
        addLignes(e, lignes);
        return ecritureRepo.save(e);
    }

    /**
     * Écriture reprise d'un autre logiciel (import Sage) : plusieurs écritures par import, mêmes contrôles
     * que la saisie (équilibre, comptes du plan) ; comptesConnus évite une requête par ligne.
     */
    @Transactional
    public Ecriture creerEcritureImportee(String source, Long sourceId, LocalDate date, JournalCode journal,
                                         String piece, String libelle, List<LigneRequest> lignes,
                                         Set<String> comptesConnus) {
        Ecriture e = new Ecriture();
        e.setSource(source);
        e.setSourceId(sourceId);
        e.setDateEcriture(date);
        e.setJournal(journal);
        e.setNumeroPiece(tronquer(piece, 60));
        e.setLibelle(tronquer(libelle == null || libelle.isBlank() ? "Écriture importée" : libelle.trim(), 250));
        addLignes(e, lignes.stream().map(l -> new LigneRequest(l.compte(), tronquer(l.libelle(), 250), l.debit(), l.credit()))
                .toList(), comptesConnus::contains);
        return ecritureRepo.save(e);
    }

    /** Supprime toutes les écritures d'une origine (par exemple un import Sage) ; renvoie leur nombre. */
    @Transactional
    public int supprimerParSource(String source, Long sourceId) {
        List<Ecriture> list = ecritureRepo.findBySourceAndSourceId(source, sourceId);
        ecritureRepo.deleteAll(list);
        return list.size();
    }

    private static String tronquer(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    @Transactional
    public void deleteAuto(String source, Long sourceId) {
        ecritureRepo.findFirstBySourceAndSourceId(source, sourceId).ifPresent(ecritureRepo::delete);
    }

    // ------------------------------------------------------------------ états

    @Transactional(readOnly = true)
    public GrandLivre grandLivre(String compte, Periode p) {
        BigDecimal solde = Money.nz(ligneRepo.soldeAvant(compte, p.debut()));
        BigDecimal initial = solde;
        BigDecimal td = BigDecimal.ZERO;
        BigDecimal tc = BigDecimal.ZERO;
        List<GrandLivreLigne> rows = new ArrayList<>();
        for (LigneEcriture l : ligneRepo.grandLivre(compte, p.debut(), p.fin())) {
            solde = solde.add(l.getDebit()).subtract(l.getCredit());
            td = td.add(l.getDebit());
            tc = tc.add(l.getCredit());
            Ecriture e = l.getEcriture();
            rows.add(new GrandLivreLigne(e.getDateEcriture(), e.getJournal(), e.getNumeroPiece(), l.getLibelle(),
                    l.getCompte(), l.getDebit(), l.getCredit(), solde));
        }
        String lib = compteRepo.findByNumero(compte).map(CompteComptable::getLibelle)
                .orElse("Comptes commençant par " + compte);
        return new GrandLivre(compte, lib, initial, rows, td, tc, solde);
    }

    @Transactional(readOnly = true)
    public List<BalanceLigne> balance(Periode p) {
        Map<String, String> libelles = libellesComptes();
        Map<String, BigDecimal> initiaux = new HashMap<>();
        ligneRepo.soldesAvant(p.debut()).forEach(r -> initiaux.put((String) r[0], (BigDecimal) r[1]));
        Map<String, BigDecimal[]> mvts = new HashMap<>();
        ligneRepo.mouvements(p.debut(), p.fin())
                .forEach(r -> mvts.put((String) r[0], new BigDecimal[]{(BigDecimal) r[1], (BigDecimal) r[2]}));

        TreeSet<String> comptes = new TreeSet<>(initiaux.keySet());
        comptes.addAll(mvts.keySet());
        List<BalanceLigne> out = new ArrayList<>();
        for (String c : comptes) {
            BigDecimal si = Money.nz(initiaux.get(c));
            BigDecimal[] m = mvts.getOrDefault(c, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal md = Money.nz(m[0]);
            BigDecimal mc = Money.nz(m[1]);
            if (si.signum() == 0 && md.signum() == 0 && mc.signum() == 0) {
                continue;
            }
            BigDecimal sf = si.add(md).subtract(mc);
            out.add(new BalanceLigne(c, libelles.getOrDefault(c, ""), c.charAt(0) - '0',
                    si.signum() > 0 ? si : BigDecimal.ZERO, si.signum() < 0 ? si.negate() : BigDecimal.ZERO,
                    md, mc,
                    sf.signum() > 0 ? sf : BigDecimal.ZERO, sf.signum() < 0 ? sf.negate() : BigDecimal.ZERO));
        }
        return out;
    }

    /** Compte de résultat simplifié : classe 7 (produits) moins classe 6 (charges) sur la période. */
    @Transactional(readOnly = true)
    public Resultat resultat(Periode p) {
        Map<String, String> libelles = libellesComptes();
        List<BalanceLigne> produits = new ArrayList<>();
        List<BalanceLigne> charges = new ArrayList<>();
        BigDecimal tp = BigDecimal.ZERO;
        BigDecimal tch = BigDecimal.ZERO;
        for (Object[] r : ligneRepo.mouvements(p.debut(), p.fin())) {
            String c = (String) r[0];
            BigDecimal d = Money.nz((BigDecimal) r[1]);
            BigDecimal cr = Money.nz((BigDecimal) r[2]);
            if (c.startsWith("7")) {
                BigDecimal net = cr.subtract(d);
                tp = tp.add(net);
                produits.add(new BalanceLigne(c, libelles.getOrDefault(c, ""), 7, null, null, d, cr, null, net));
            } else if (c.startsWith("6")) {
                BigDecimal net = d.subtract(cr);
                tch = tch.add(net);
                charges.add(new BalanceLigne(c, libelles.getOrDefault(c, ""), 6, null, null, d, cr, net, null));
            }
        }
        return new Resultat(tp, tch, tp.subtract(tch), produits, charges);
    }

    // ------------------------------------------------------------------ mapping

    public Map<String, String> libellesComptes() {
        return compteRepo.findAll().stream()
                .collect(Collectors.toMap(CompteComptable::getNumero, CompteComptable::getLibelle, (a, b) -> a));
    }

    private EcritureDto toDto(Ecriture e, Map<String, String> libelles) {
        List<LigneDto> lignes = e.getLignes().stream()
                .map(l -> new LigneDto(l.getId(), l.getCompte(), libelles.getOrDefault(l.getCompte(), ""),
                        l.getLibelle(), l.getDebit(), l.getCredit()))
                .toList();
        BigDecimal td = e.getLignes().stream().map(LigneEcriture::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tc = e.getLignes().stream().map(LigneEcriture::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new EcritureDto(e.getId(), e.getDateEcriture(), e.getJournal(), e.getNumeroPiece(), e.getLibelle(),
                e.getSource(), e.getSourceId(), td, tc, lignes, e.getCreatedBy(), e.getCreatedAt());
    }
}
