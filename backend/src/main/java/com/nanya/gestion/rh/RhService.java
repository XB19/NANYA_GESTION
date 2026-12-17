package com.nanya.gestion.rh;

import com.nanya.gestion.justificatif.JustificatifService;
import com.nanya.gestion.justificatif.PieceJointe;
import com.nanya.gestion.common.ApiException;
import com.nanya.gestion.common.Money;
import com.nanya.gestion.common.Periode;
import com.nanya.gestion.common.SecurityUtils;
import com.nanya.gestion.compta.ComptaService;
import com.nanya.gestion.compta.EcritureDtos.LigneRequest;
import com.nanya.gestion.compta.JournalCode;
import com.nanya.gestion.parametre.ParametreService;
import com.nanya.gestion.rh.EmployeDtos.EmployeDto;
import com.nanya.gestion.rh.EmployeDtos.EmployeRequest;
import com.nanya.gestion.rh.EmployeDtos.EmployeResume;
import com.nanya.gestion.rh.RhDtos.AvanceDto;
import com.nanya.gestion.rh.RhDtos.AvanceRequest;
import com.nanya.gestion.rh.RhDtos.BulletinDto;
import com.nanya.gestion.rh.RhDtos.BulletinUpdate;
import com.nanya.gestion.rh.RhDtos.CongeDto;
import com.nanya.gestion.rh.RhDtos.CongeRequest;
import com.nanya.gestion.rh.RhDtos.DecisionRequest;
import com.nanya.gestion.rh.RhDtos.PaiementRequest;
import com.nanya.gestion.tresorerie.MouvementTresorerie.Sens;
import com.nanya.gestion.tresorerie.TresorerieService;
import com.nanya.gestion.tresorerie.TresorerieService.MouvementRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

@Service
@RequiredArgsConstructor
public class RhService {

    public static final String SOURCE_AVANCE = "AVANCE";
    public static final String SOURCE_PAIE = "PAIE";
    public static final String SOURCE_PAIEMENT = "PAIEMENT_SALAIRE";

    private static final Set<Conge.Type> NON_PAYES = Set.of(Conge.Type.SANS_SOLDE, Conge.Type.ABSENCE);

    private final EmployeRepository employeRepo;
    private final com.nanya.gestion.sync.PosteLocalService postes;
    private final CongeRepository congeRepo;
    private final AvanceRepository avanceRepo;
    private final JustificatifService justificatifs;
    private final BulletinRepository bulletinRepo;
    private final ParametreService parametres;
    private final ComptaService comptaService;
    private final TresorerieService tresorerieService;

    // ================================================================== employés

    @Transactional(readOnly = true)
    public List<EmployeDto> employes() {
        return employeRepo.findAll(Sort.by("nom", "prenom")).stream().map(EmployeDto::from).toList();
    }

    @Transactional(readOnly = true)
    public EmployeDto employeDto(Long id) {
        return EmployeDto.from(employe(id));
    }

    @Transactional(readOnly = true)
    public List<EmployeResume> annuaire(boolean chauffeursSeulement) {
        return employeRepo.findByStatutOrderByNomAscPrenomAsc(Employe.Statut.ACTIF).stream()
                .filter(e -> !chauffeursSeulement || e.isChauffeur())
                .map(EmployeResume::from).toList();
    }

    @Transactional
    public EmployeDto saveEmploye(Long id, EmployeRequest r) {
        Employe e = id == null ? new Employe() : employe(id);
        String matricule = r.matricule() == null || r.matricule().isBlank() ? null : r.matricule().trim().toUpperCase();
        if (matricule != null && !matricule.equals(e.getMatricule()) && employeRepo.existsByMatricule(matricule)) {
            throw ApiException.conflict("Le matricule " + matricule + " est déjà utilisé");
        }
        if (r.dateFinContrat() != null && r.dateFinContrat().isBefore(r.dateEmbauche())) {
            throw ApiException.badRequest("La fin de contrat doit être postérieure à la date d'embauche");
        }
        if (r.typeContrat() == Employe.TypeContrat.CDD && r.dateFinContrat() == null) {
            throw ApiException.badRequest("Un CDD doit avoir une date de fin de contrat");
        }
        e.setMatricule(matricule != null ? matricule : (e.getMatricule() != null ? e.getMatricule() : nextMatricule()));
        e.setNom(r.nom().trim());
        e.setPrenom(r.prenom().trim());
        e.setSexe(blankToNull(r.sexe()));
        e.setDateNaissance(r.dateNaissance());
        e.setTelephone(blankToNull(r.telephone()));
        e.setAdresse(blankToNull(r.adresse()));
        e.setNumeroPiece(blankToNull(r.numeroPiece()));
        e.setPoste(r.poste().trim());
        e.setDepartement(r.departement());
        e.setTypeContrat(r.typeContrat());
        e.setDateEmbauche(r.dateEmbauche());
        e.setDateFinContrat(r.dateFinContrat());
        e.setSalaireBase(r.salaireBase());
        e.setPrimesFixes(Money.nz(r.primesFixes()));
        e.setNumeroCnss(blankToNull(r.numeroCnss()));
        e.setNumeroPermis(blankToNull(r.numeroPermis()));
        e.setChauffeur(r.chauffeur());
        e.setSituationFamiliale(blankToNull(r.situationFamiliale()));
        e.setNombreEnfants(r.nombreEnfants());
        e.setBanque(blankToNull(r.banque()));
        e.setNumeroCompte(blankToNull(r.numeroCompte()));
        e.setStatut(r.statut() == null ? Employe.Statut.ACTIF : r.statut());
        e.setObservations(blankToNull(r.observations()));
        return EmployeDto.from(employeRepo.save(e));
    }

    @Transactional
    public void deleteEmploye(Long id) {
        Employe e = employe(id);
        if (bulletinRepo.existsByEmployeId(id) || avanceRepo.existsByEmployeId(id) || congeRepo.existsByEmployeId(id)) {
            throw ApiException.conflict("Cet employé a un historique (paie, avances ou congés) : passez-le au statut « Sorti » "
                    + "plutôt que de le supprimer");
        }
        employeRepo.delete(e);
        employeRepo.flush();
    }

    public String nextMatricule() {
        // Mode hybride : millier propre à chaque poste (poste 1 : EMP-1001…, en ligne : EMP-0001…).
        long n = postes.tranche() * 1000L + 1;
        String m;
        do {
            m = String.format("EMP-%04d", n++);
        } while (employeRepo.existsByMatricule(m));
        return m;
    }

    private Employe employe(Long id) {
        return employeRepo.findById(id).orElseThrow(() -> ApiException.notFound("Employé"));
    }

    // ================================================================== congés

    @Transactional(readOnly = true)
    public List<CongeDto> conges() {
        return congeRepo.findAllWithEmploye().stream().map(CongeDto::from).toList();
    }

    @Transactional
    public CongeDto saveConge(Long id, CongeRequest req) {
        if (req.dateFin().isBefore(req.dateDebut())) {
            throw ApiException.badRequest("La date de fin doit être postérieure à la date de début");
        }
        Conge c = id == null ? new Conge() : congeRepo.findById(id).orElseThrow(() -> ApiException.notFound("Congé"));
        if (c.getStatut() != Conge.Statut.EN_ATTENTE) {
            throw ApiException.badRequest("Un congé déjà traité ne peut plus être modifié");
        }
        Employe e = employe(req.employeId());
        for (Conge autre : congeRepo.chevauchements(e.getId(), req.dateDebut(), req.dateFin())) {
            if (!autre.getId().equals(c.getId())) {
                throw ApiException.conflict("Cette période chevauche un autre congé de l'employé (du "
                        + autre.getDateDebut() + " au " + autre.getDateFin() + ")");
            }
        }
        c.setEmploye(e);
        c.setType(req.type());
        c.setDateDebut(req.dateDebut());
        c.setDateFin(req.dateFin());
        c.setNombreJours((int) ChronoUnit.DAYS.between(req.dateDebut(), req.dateFin()) + 1);
        c.setMotif(req.motif());
        return CongeDto.from(congeRepo.save(c));
    }

    @Transactional
    public CongeDto decider(Long id, DecisionRequest req) {
        Conge c = congeRepo.findById(id).orElseThrow(() -> ApiException.notFound("Congé"));
        if (req.statut() == Conge.Statut.EN_ATTENTE) {
            throw ApiException.badRequest("Décision invalide");
        }
        if (c.getStatut() != Conge.Statut.EN_ATTENTE) {
            throw ApiException.badRequest("Ce congé a déjà été " + (c.getStatut() == Conge.Statut.APPROUVE ? "approuvé" : "refusé")
                    + " : annulez d'abord la décision");
        }
        if (req.statut() == Conge.Statut.APPROUVE) {
            exigerPaieOuverte(c);
        }
        c.setStatut(req.statut());
        c.setDecisionPar(SecurityUtils.currentUser());
        c.setCommentaireDecision(req.commentaire());
        recalculerMoisConcernes(c);
        return CongeDto.from(c);
    }

    /** Remet un congé approuvé ou refusé en attente (erreur de saisie), si la paie concernée n'est pas clôturée. */
    @Transactional
    public CongeDto annulerDecision(Long id) {
        Conge c = congeRepo.findById(id).orElseThrow(() -> ApiException.notFound("Congé"));
        if (c.getStatut() == Conge.Statut.EN_ATTENTE) {
            throw ApiException.badRequest("Ce congé est déjà en attente");
        }
        if (c.getStatut() == Conge.Statut.APPROUVE) {
            exigerPaieOuverte(c);
        }
        c.setStatut(Conge.Statut.EN_ATTENTE);
        c.setDecisionPar(null);
        c.setCommentaireDecision(null);
        recalculerMoisConcernes(c);
        return CongeDto.from(c);
    }

    @Transactional
    public void deleteConge(Long id) {
        Conge c = congeRepo.findById(id).orElseThrow(() -> ApiException.notFound("Congé"));
        if (c.getStatut() == Conge.Statut.APPROUVE) {
            throw ApiException.badRequest("Un congé approuvé ne peut pas être supprimé");
        }
        congeRepo.delete(c);
    }

    /** Un congé non payé ne peut pas changer de statut si la paie d'un mois qu'il couvre est déjà validée. */
    private void exigerPaieOuverte(Conge c) {
        if (!NON_PAYES.contains(c.getType())) {
            return;
        }
        for (String m : moisCouverts(c)) {
            if (bulletinRepo.estCloture(c.getEmploye().getId(), m)) {
                throw ApiException.badRequest("La paie de " + m + " est déjà validée pour cet employé : "
                        + "repassez le bulletin en brouillon d'abord");
            }
        }
    }

    private void recalculerMoisConcernes(Conge c) {
        if (NON_PAYES.contains(c.getType())) {
            congeRepo.flush();
            for (String m : moisCouverts(c)) {
                recalculerSiBrouillon(c.getEmploye().getId(), m);
            }
        }
    }

    private static Set<String> moisCouverts(Conge c) {
        Set<String> mois = new TreeSet<>();
        for (YearMonth m = YearMonth.from(c.getDateDebut()); !m.isAfter(YearMonth.from(c.getDateFin())); m = m.plusMonths(1)) {
            mois.add(m.toString());
        }
        return mois;
    }

    // ================================================================== avances

    @Transactional(readOnly = true)
    public List<AvanceDto> avances() {
        return avanceRepo.findAllWithEmploye().stream().map(AvanceDto::from).toList();
    }

    @Transactional
    public AvanceDto saveAvance(Long id, AvanceRequest req) {
        AvanceSalaire a = id == null ? new AvanceSalaire()
                : avanceRepo.findById(id).orElseThrow(() -> ApiException.notFound("Avance"));
        String ancienMois = a.getMoisRetenue();
        Long ancienEmploye = a.getEmploye() == null ? null : a.getEmploye().getId();
        if (a.getId() != null && bulletinRepo.estCloture(ancienEmploye, ancienMois)) {
            throw ApiException.badRequest("La paie de " + ancienMois + " est déjà validée pour cet employé");
        }
        Employe e = employe(req.employeId());
        if (bulletinRepo.estCloture(e.getId(), req.moisRetenue())) {
            throw ApiException.badRequest("La paie de " + req.moisRetenue() + " est déjà validée pour cet employé");
        }
        a.setEmploye(e);
        a.setDateAvance(req.dateAvance());
        a.setMontant(req.montant());
        a.setMoisRetenue(req.moisRetenue());
        a.setPayeeVia(req.payeeVia());
        a.setMotif(req.motif());
        a.setJustificatif(justificatifs.pieceJointe(req.justificatif()));
        a = avanceRepo.save(a);
        tresorerieService.upsertAuto(SOURCE_AVANCE, a.getId(), new MouvementRequest(a.getDateAvance(), a.getPayeeVia(),
                Sens.SORTIE, a.getMontant(), "Avance sur salaire - " + e.getNomComplet(), "421",
                e.getNomComplet(), e.getMatricule(), PieceJointe.ref(a.getJustificatif())));
        avanceRepo.flush();
        recalculerSiBrouillon(e.getId(), a.getMoisRetenue());
        if (ancienEmploye != null && (!ancienEmploye.equals(e.getId()) || !ancienMois.equals(a.getMoisRetenue()))) {
            recalculerSiBrouillon(ancienEmploye, ancienMois);
        }
        return AvanceDto.from(a);
    }

    @Transactional
    public void deleteAvance(Long id) {
        AvanceSalaire a = avanceRepo.findById(id).orElseThrow(() -> ApiException.notFound("Avance"));
        if (bulletinRepo.estCloture(a.getEmploye().getId(), a.getMoisRetenue())) {
            throw ApiException.badRequest("La paie de " + a.getMoisRetenue() + " est déjà validée : suppression impossible");
        }
        tresorerieService.deleteAuto(SOURCE_AVANCE, a.getId());
        avanceRepo.delete(a);
        avanceRepo.flush();
        recalculerSiBrouillon(a.getEmploye().getId(), a.getMoisRetenue());
    }

    // ================================================================== paie

    @Transactional(readOnly = true)
    public List<BulletinDto> bulletins(String mois) {
        return bulletinRepo.findByMois(mois).stream().map(BulletinDto::from).toList();
    }

    @Transactional(readOnly = true)
    public BulletinDto bulletin(Long id) {
        return BulletinDto.from(findBulletin(id));
    }

    /**
     * Crée les bulletins manquants du mois (employés actifs, en contrat sur le mois) et recalcule
     * tous les brouillons : absences, avances, ancienneté et paramètres sont relus à chaque fois.
     */
    @Transactional
    public List<BulletinDto> generer(String mois) {
        YearMonth ym = YearMonth.parse(mois);
        for (Employe e : employeRepo.findByStatutOrderByNomAscPrenomAsc(Employe.Statut.ACTIF)) {
            if (e.getDateEmbauche() != null && e.getDateEmbauche().isAfter(ym.atEndOfMonth())) {
                continue;
            }
            if (e.getDateFinContrat() != null && e.getDateFinContrat().isBefore(ym.atDay(1))) {
                continue;
            }
            if (bulletinRepo.findByEmployeIdAndMois(e.getId(), mois).isEmpty()) {
                BulletinPaie b = new BulletinPaie();
                b.setEmploye(e);
                b.setMois(mois);
                b.setPrimes(Money.nz(e.getPrimesFixes()));
                bulletinRepo.save(b);
            }
        }
        for (BulletinPaie b : bulletinRepo.findByMois(mois)) {
            if (b.getStatut() == BulletinPaie.Statut.BROUILLON) {
                calculer(b);
            }
        }
        return bulletins(mois);
    }

    @Transactional
    public BulletinDto modifier(Long id, BulletinUpdate req) {
        BulletinPaie b = findBulletin(id);
        exigerStatut(b, BulletinPaie.Statut.BROUILLON);
        b.setPrimes(Money.nz(req.primes()));
        b.setHeuresSupplementaires(Money.nz(req.heuresSupplementaires()));
        b.setIndemnites(Money.nz(req.indemnites()));
        b.setAutresRetenues(Money.nz(req.autresRetenues()));
        b.setImpotSurSalaire(Money.nz(req.impotSurSalaire()));
        b.setJoursAbsenceForce(req.joursAbsenceForce());
        b.setObservations(req.observations());
        calculer(b);
        return BulletinDto.from(b);
    }

    @Transactional
    public BulletinDto valider(Long id) {
        BulletinPaie b = findBulletin(id);
        valider(b);
        return BulletinDto.from(b);
    }

    private void valider(BulletinPaie b) {
        exigerStatut(b, BulletinPaie.Statut.BROUILLON);
        calculer(b);
        if (b.getNetAPayer().signum() < 0) {
            throw ApiException.badRequest("Le net à payer de " + b.getEmploye().getNomComplet() + " est négatif");
        }
        b.setStatut(BulletinPaie.Statut.VALIDE);
        comptabiliser(b);
    }

    @Transactional
    public List<BulletinDto> validerMois(String mois) {
        for (BulletinPaie b : bulletinRepo.findByMois(mois)) {
            if (b.getStatut() == BulletinPaie.Statut.BROUILLON) {
                valider(b);
            }
        }
        return bulletins(mois);
    }

    @Transactional
    public BulletinDto payer(Long id, PaiementRequest req) {
        BulletinPaie b = findBulletin(id);
        exigerStatut(b, BulletinPaie.Statut.VALIDE);
        b.setStatut(BulletinPaie.Statut.PAYE);
        b.setDatePaiement(req.datePaiement());
        b.setPayeVia(req.via());
        Employe e = b.getEmploye();
        if (b.getNetAPayer().signum() > 0) {
            tresorerieService.upsertAuto(SOURCE_PAIEMENT, b.getId(), new MouvementRequest(req.datePaiement(), req.via(),
                    Sens.SORTIE, b.getNetAPayer(), "Salaire " + b.getMois() + " - " + e.getNomComplet(), "422",
                    e.getNomComplet(), "PAIE-" + b.getMois()));
        }
        return BulletinDto.from(b);
    }

    @Transactional
    public BulletinDto annuler(Long id) {
        BulletinPaie b = findBulletin(id);
        if (b.getStatut() == BulletinPaie.Statut.PAYE) {
            tresorerieService.deleteAuto(SOURCE_PAIEMENT, b.getId());
            b.setStatut(BulletinPaie.Statut.VALIDE);
            b.setDatePaiement(null);
            b.setPayeVia(null);
        } else if (b.getStatut() == BulletinPaie.Statut.VALIDE) {
            comptaService.deleteAuto(SOURCE_PAIE, b.getId());
            b.setStatut(BulletinPaie.Statut.BROUILLON);
            calculer(b);
        }
        return BulletinDto.from(b);
    }

    @Transactional
    public void supprimer(Long id) {
        BulletinPaie b = findBulletin(id);
        exigerStatut(b, BulletinPaie.Statut.BROUILLON);
        bulletinRepo.delete(b);
    }

    private void recalculerSiBrouillon(Long employeId, String mois) {
        bulletinRepo.findByEmployeIdAndMois(employeId, mois)
                .filter(b -> b.getStatut() == BulletinPaie.Statut.BROUILLON)
                .ifPresent(this::calculer);
    }

    /** Jours non payés du mois, d'après les congés sans solde et absences approuvés. */
    int joursAbsence(Long employeId, YearMonth ym) {
        Periode p = Periode.ofMonth(ym);
        int jours = 0;
        for (Conge c : congeRepo.absencesNonPayees(employeId, p.debut(), p.fin())) {
            LocalDate d = c.getDateDebut().isBefore(p.debut()) ? p.debut() : c.getDateDebut();
            LocalDate f = c.getDateFin().isAfter(p.fin()) ? p.fin() : c.getDateFin();
            jours += (int) ChronoUnit.DAYS.between(d, f) + 1;
        }
        return Math.min(30, jours);
    }

    /**
     * Recalcule un brouillon. Les absences sont relues à chaque fois (auparavant elles étaient figées
     * à la création du bulletin et un congé approuvé ensuite n'était jamais déduit).
     */
    void calculer(BulletinPaie b) {
        Employe e = b.getEmploye();
        int jours = b.getJoursAbsenceForce() != null ? b.getJoursAbsenceForce()
                : joursAbsence(e.getId(), YearMonth.parse(b.getMois()));
        BigDecimal avances = Money.nz(avanceRepo.totalPourMois(e.getId(), b.getMois()));
        MoteurPaie.calculer(b, e, parametres.getDecimal(ParametreService.TAUX_CNSS_SALARIE),
                parametres.getDecimal(ParametreService.TAUX_CNSS_PATRONAL), jours, avances);
    }

    /** Écriture de paie : charges de personnel et dettes sociales/fiscales. */
    private void comptabiliser(BulletinPaie b) {
        Employe e = b.getEmploye();
        String lib = "Paie " + b.getMois() + " - " + e.getNomComplet();
        List<LigneRequest> l = new ArrayList<>();
        add(l, "661", "Salaire brut", b.getSalaireBrut(), true);
        add(l, "664", "CNSS part patronale", b.getCnssPatronale(), true);
        add(l, "431", "CNSS (salariale + patronale)", b.getCnssSalarie().add(b.getCnssPatronale()), false);
        add(l, "447", "Impôt sur salaire retenu", b.getImpotSurSalaire(), false);
        add(l, "421", "Récupération avances", b.getAvances(), false);
        add(l, "4286", "Autres retenues", b.getAutresRetenues(), false);
        add(l, "422", "Net à payer", b.getNetAPayer(), false);
        if (l.size() >= 2) {
            comptaService.postAuto(SOURCE_PAIE, b.getId(), YearMonth.parse(b.getMois()).atEndOfMonth(), JournalCode.PAIE,
                    "PAIE-" + b.getMois() + "-" + e.getMatricule(), lib, l);
        }
    }

    private static void add(List<LigneRequest> l, String compte, String libelle, BigDecimal montant, boolean debit) {
        if (montant != null && montant.signum() > 0) {
            l.add(new LigneRequest(compte, libelle, debit ? montant : null, debit ? null : montant));
        }
    }

    private BulletinPaie findBulletin(Long id) {
        return bulletinRepo.findById(id).orElseThrow(() -> ApiException.notFound("Bulletin"));
    }

    private static void exigerStatut(BulletinPaie b, BulletinPaie.Statut attendu) {
        if (b.getStatut() != attendu) {
            throw ApiException.badRequest("Action impossible : le bulletin est au statut " + b.getStatut());
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
