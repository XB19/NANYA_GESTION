package com.nanya.gestion.vente;

import com.nanya.gestion.referentiel.TiersService;
import com.nanya.gestion.justificatif.JustificatifService;
import com.nanya.gestion.justificatif.PieceJointe;
import com.nanya.gestion.common.ApiException;
import com.nanya.gestion.common.Money;
import com.nanya.gestion.common.Periode;
import com.nanya.gestion.compta.ComptaService;
import com.nanya.gestion.compta.EcritureDtos.LigneRequest;
import com.nanya.gestion.compta.JournalCode;
import com.nanya.gestion.referentiel.Camion;
import com.nanya.gestion.referentiel.CamionRepository;
import com.nanya.gestion.referentiel.Client;
import com.nanya.gestion.transport.TransportDtos.Ref;
import com.nanya.gestion.tresorerie.MouvementTresorerie.CompteTresorerie;
import com.nanya.gestion.tresorerie.MouvementTresorerie.Sens;
import com.nanya.gestion.tresorerie.TresorerieService;
import com.nanya.gestion.tresorerie.TresorerieService.MouvementRequest;
import com.nanya.gestion.vente.VenteDtos.ChargementDto;
import com.nanya.gestion.vente.VenteDtos.ChargementRequest;
import com.nanya.gestion.vente.VenteDtos.CommandeDto;
import com.nanya.gestion.vente.VenteDtos.CommandeRequest;
import com.nanya.gestion.vente.VenteDtos.EnlevementDto;
import com.nanya.gestion.vente.VenteDtos.EnlevementRequest;
import com.nanya.gestion.vente.VenteDtos.EtatTransportLigne;
import com.nanya.gestion.vente.VenteDtos.SituationVente;
import com.nanya.gestion.vente.VenteDtos.TonnageRegion;
import com.nanya.gestion.vente.VenteDtos.VersementDto;
import com.nanya.gestion.vente.VenteDtos.VersementRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Circuit de vente : versement à l'usine → bon de commande → bon de chargement → bon d'enlèvement (livraison client).
 * Écritures générées : versement (trésorerie / 401), commande (achats 601/401), enlèvement (ventes 411/701).
 */
@Service
@RequiredArgsConstructor
public class VenteService {

    public static final String SRC_VERSEMENT = "VERSEMENT";
    public static final String SRC_COMMANDE = "COMMANDE";
    public static final String SRC_ENLEVEMENT = "ENLEVEMENT";

    private final VersementRepository versementRepo;
    private final JustificatifService justificatifs;
    private final BonCommandeRepository commandeRepo;
    private final BonChargementRepository chargementRepo;
    private final BonEnlevementRepository enlevementRepo;
    private final CamionRepository camionRepo;
    private final TiersService tiers;
    private final com.nanya.gestion.sync.PosteLocalService postes;
    private final TresorerieService tresorerie;
    private final ComptaService compta;

    // ================================================================= versements

    @Transactional(readOnly = true)
    public List<VersementDto> versements(Periode p) {
        return versementRepo.search(p.debut(), p.fin()).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<VersementDto> tousVersements() {
        return versementRepo.findAll().stream()
                .sorted(Comparator.comparing(Versement::getDateVersement).reversed())
                .map(this::toDto).toList();
    }

    @Transactional
    public VersementDto saveVersement(Long id, VersementRequest req) {
        Versement v = id == null ? new Versement() : findVersement(id);
        String ref = req.reference().trim();
        if (!ref.equals(v.getReference()) && versementRepo.existsByReference(ref)) {
            throw ApiException.conflict("Un versement avec la référence " + ref + " existe déjà");
        }
        v.setDateVersement(req.dateVersement());
        v.setTypeVersement(req.typeVersement());
        v.setNumeroCompte(req.numeroCompte());
        v.setUsine(req.usine());
        v.setPersonneTitre(req.personneTitre());
        v.setPersonneNom(req.personneNom());
        v.setReference(ref);
        v.setMontant(req.montant());
        v.setObservations(req.observations());
        v.setJustificatif(justificatifs.pieceJointe(req.justificatif()));
        v = versementRepo.save(v);

        CompteTresorerie via = v.getTypeVersement() == Versement.TypeVersement.ESPECE
                ? CompteTresorerie.CAISSE : CompteTresorerie.BANQUE;
        String usine = v.getUsine() == null || v.getUsine().isBlank() ? "usine" : v.getUsine();
        tresorerie.upsertAuto(SRC_VERSEMENT, v.getId(), new MouvementRequest(v.getDateVersement(), via, Sens.SORTIE,
                v.getMontant(), "Versement " + usine + " réf. " + v.getReference(), "401", usine, v.getReference(),
                PieceJointe.ref(v.getJustificatif())));
        return toDto(v);
    }

    @Transactional
    public void deleteVersement(Long id) {
        Versement v = findVersement(id);
        if (commandeRepo.existsByVersementId(id)) {
            throw ApiException.badRequest("Ce versement est rattaché à des bons de commande");
        }
        tresorerie.deleteAuto(SRC_VERSEMENT, id);
        versementRepo.delete(v);
    }

    private Versement findVersement(Long id) {
        return versementRepo.findById(id).orElseThrow(() -> ApiException.notFound("Versement"));
    }

    private VersementDto toDto(Versement v) {
        BigDecimal cmd = Money.nz(commandeRepo.totalParVersement(v.getId()));
        return new VersementDto(v.getId(), v.getDateVersement(), v.getTypeVersement(), v.getNumeroCompte(),
                v.getUsine(), v.getPersonneTitre(), v.getPersonneNom(), v.getReference(), v.getMontant(), cmd,
                v.getMontant().subtract(cmd), v.getObservations(), PieceJointe.ref(v.getJustificatif()), v.getCreatedBy());
    }

    // ================================================================= bons de commande

    @Transactional(readOnly = true)
    public List<CommandeDto> commandes(Periode p) {
        List<BonCommande> list = p == null ? commandeRepo.findAllWithVersement() : commandeRepo.search(p.debut(), p.fin());
        return list.stream().map(this::toDto).toList();
    }

    @Transactional
    public CommandeDto saveCommande(Long id, CommandeRequest req) {
        BonCommande c = id == null ? new BonCommande() : findCommande(id);
        String numero = req.numero() == null ? "" : req.numero().trim();
        if (numero.isEmpty()) {
            numero = c.getNumero() != null ? c.getNumero() : prochainNumeroCommande(req.dateCommande());
        }
        if (!numero.equals(c.getNumero()) && commandeRepo.existsByNumero(numero)) {
            throw ApiException.conflict("Le bon de commande " + numero + " existe déjà");
        }
        if (c.getId() != null) {
            BigDecimal enleve = Money.nz(enlevementRepo.quantiteEnleveeParCommande(c.getId()));
            if (req.quantite().compareTo(enleve) < 0) {
                throw ApiException.badRequest("La quantité ne peut pas être inférieure à la quantité déjà enlevée ("
                        + enleve.stripTrailingZeros().toPlainString() + " t)");
            }
        }
        c.setDateCommande(req.dateCommande());
        c.setNumero(numero);
        c.setVersement(req.versementId() == null ? null : findVersement(req.versementId()));
        c.setProduit(req.produit());
        c.setQuantite(req.quantite());
        c.setMontant(req.montant());
        c.setObservations(req.observations());
        c = commandeRepo.save(c);

        compta.postAuto(SRC_COMMANDE, c.getId(), c.getDateCommande(), JournalCode.ACHATS, c.getNumero(),
                "Bon de commande " + c.getNumero() + (c.getProduit() == null ? "" : " - " + c.getProduit()),
                List.of(new LigneRequest("601", null, c.getMontant(), null),
                        new LigneRequest("401", null, null, c.getMontant())));
        return toDto(c);
    }

    /** Numéro au format du client : NNN/MM/AAAA, la séquence repart à 001 chaque mois. */
    @Transactional(readOnly = true)
    public String prochainNumeroCommande(LocalDate date) {
        LocalDate d = date == null ? LocalDate.now() : date;
        String suffixe = String.format("/%02d/%d", d.getMonthValue(), d.getYear());
        // Mode hybride : chaque poste a sa centaine (poste 1 : 101 à 199, poste 2 : 201 à 299…, en ligne : 001 à 099)
        // pour que deux postes hors ligne ne donnent jamais le même numéro.
        int debut = postes.tranche() * 100;
        int max = debut, maxGlobal = 0;
        for (String n : commandeRepo.numerosLike("%" + suffixe)) {
            String tete = n.substring(0, n.length() - suffixe.length());
            if (!tete.matches("\\d{1,6}")) continue;
            int v = Integer.parseInt(tete);
            maxGlobal = Math.max(maxGlobal, v);
            if (v > debut && v < debut + 100) max = Math.max(max, v);
        }
        int suivant = max + 1 < debut + 100 ? max + 1 : maxGlobal + 1;
        return String.format("%03d", suivant) + suffixe;
    }

    @Transactional
    public void deleteCommande(Long id) {
        BonCommande c = findCommande(id);
        if (enlevementRepo.existsByCommandeId(id)) {
            throw ApiException.badRequest("Ce bon de commande possède des bons d'enlèvement");
        }
        compta.deleteAuto(SRC_COMMANDE, id);
        commandeRepo.delete(c);
    }

    private BonCommande findCommande(Long id) {
        return commandeRepo.findById(id).orElseThrow(() -> ApiException.notFound("Bon de commande"));
    }

    private CommandeDto toDto(BonCommande c) {
        BigDecimal enleve = Money.nz(enlevementRepo.quantiteEnleveeParCommande(c.getId()));
        return new CommandeDto(c.getId(), c.getDateCommande(), c.getNumero(),
                c.getVersement() == null ? null : new Ref(c.getVersement().getId(), c.getVersement().getReference()),
                c.getProduit(), c.getQuantite(), c.getMontant(), Money.div(c.getMontant(), c.getQuantite()),
                enleve, c.getQuantite().subtract(enleve), c.getObservations(), c.getCreatedBy());
    }

    // ================================================================= bons d'enlèvement (CIMCO)

    @Transactional(readOnly = true)
    public List<EnlevementDto> enlevements(Periode p) {
        List<BonEnlevement> list = p == null ? enlevementRepo.findAllWithCommande()
                : enlevementRepo.search(p.debut(), p.fin());
        return list.stream().map(this::toDto).toList();
    }

    @Transactional
    public EnlevementDto saveEnlevement(Long id, EnlevementRequest req) {
        BonEnlevement e = id == null ? new BonEnlevement() : findEnlevement(id);
        String numero = req.numero().trim();
        if (!numero.equals(e.getNumero()) && enlevementRepo.existsByNumero(numero)) {
            throw ApiException.conflict("Le bon d'enlèvement " + numero + " existe déjà");
        }
        BonCommande cmd = findCommande(req.commandeId());
        BigDecimal dejaEnleve = Money.nz(enlevementRepo.quantiteEnleveeParCommande(cmd.getId()));
        if (e.getId() != null && e.getCommande().getId().equals(cmd.getId())) {
            dejaEnleve = dejaEnleve.subtract(e.getQuantite());
        }
        if (dejaEnleve.add(req.quantite()).compareTo(cmd.getQuantite()) > 0) {
            throw ApiException.badRequest("Tonnage supérieur au reste à enlever sur le bon de commande "
                    + cmd.getNumero() + " (reste : " + tonnes(cmd.getQuantite().subtract(dejaEnleve)) + ")");
        }
        if (e.getId() != null) {
            BigDecimal charge = Money.nz(chargementRepo.quantiteChargee(e.getId()));
            if (req.quantite().compareTo(charge) < 0) {
                throw ApiException.badRequest("Le tonnage ne peut pas être inférieur au tonnage déjà chargé ("
                        + tonnes(charge) + ")");
            }
        }
        Client client = tiers.client(req.clientId(), req.clientNom());
        if (client == null) {
            throw ApiException.badRequest("Client obligatoire");
        }
        e.setDateEnlevement(req.dateEnlevement());
        e.setNumero(numero);
        e.setCommande(cmd);
        e.setDesignation(blankToNull(req.designation()));
        e.setTypeSac(blankToNull(req.typeSac()));
        e.setQuantite(req.quantite());
        e.setRegion(req.region() == null || req.region().isBlank() ? client.getRegion() : req.region().trim());
        e.setDestination(blankToNull(req.destination()));
        e.setLieuChargement(blankToNull(req.lieuChargement()));
        e.setClient(client);
        e.setPrixLivre(req.prixLivre());
        e.setMontant(Money.mul(req.quantite(), req.prixLivre()));
        e = enlevementRepo.save(e);

        compta.postAuto(SRC_ENLEVEMENT, e.getId(), e.getDateEnlevement(), JournalCode.VENTES, e.getNumero(),
                "Vente " + e.getQuantite().stripTrailingZeros().toPlainString() + " t - " + client.getNom(),
                List.of(new LigneRequest("411", null, e.getMontant(), null),
                        new LigneRequest("701", null, null, e.getMontant())));
        return toDto(e);
    }

    @Transactional
    public void deleteEnlevement(Long id) {
        BonEnlevement e = findEnlevement(id);
        if (chargementRepo.existsByEnlevementId(id)) {
            throw ApiException.badRequest("Ce bon d'enlèvement possède des bons de chargement");
        }
        compta.deleteAuto(SRC_ENLEVEMENT, id);
        enlevementRepo.delete(e);
    }

    private BonEnlevement findEnlevement(Long id) {
        return enlevementRepo.findById(id).orElseThrow(() -> ApiException.notFound("Bon d'enlèvement"));
    }

    private EnlevementDto toDto(BonEnlevement e) {
        List<BonChargement> chs = chargementRepo.findByEnlevementId(e.getId());
        BigDecimal charge = chs.stream().map(BonChargement::getQuantite).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal transport = chs.stream().map(c -> Money.nz(c.getMontantTransport()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new EnlevementDto(e.getId(), e.getDateEnlevement(), e.getNumero(),
                new Ref(e.getCommande().getId(), e.getCommande().getNumero()), e.getDesignation(), e.getTypeSac(),
                e.getQuantite(), e.getRegion(), e.getDestination(), e.getLieuChargement(),
                new Ref(e.getClient().getId(), e.getClient().getNom()), e.getPrixLivre(), e.getMontant(),
                charge, e.getQuantite().subtract(charge), chs.size(), transport, e.getCreatedBy());
    }

    // ================================================================= bons de chargement (CIMCO)

    @Transactional(readOnly = true)
    public List<ChargementDto> chargements(Periode p) {
        List<BonChargement> list = p == null ? chargementRepo.findAllWithEnlevement()
                : chargementRepo.search(p.debut(), p.fin());
        return list.stream().map(this::toDto).toList();
    }

    @Transactional
    public ChargementDto saveChargement(Long id, ChargementRequest req) {
        BonChargement c = id == null ? new BonChargement() : findChargement(id);
        String numero = req.numero().trim();
        if (!numero.equals(c.getNumero()) && chargementRepo.existsByNumero(numero)) {
            throw ApiException.conflict("Le bon de chargement " + numero + " existe déjà");
        }
        BonEnlevement enl = findEnlevement(req.enlevementId());
        BigDecimal dejaCharge = Money.nz(chargementRepo.quantiteChargee(enl.getId()));
        if (c.getId() != null && c.getEnlevement().getId().equals(enl.getId())) {
            dejaCharge = dejaCharge.subtract(c.getQuantite());
        }
        BigDecimal reste = enl.getQuantite().subtract(dejaCharge);
        // Sans tonnage saisi, le camion charge tout le reste du bon d'enlèvement.
        BigDecimal qte = req.quantite() != null ? req.quantite() : reste;
        if (reste.signum() <= 0 || qte.signum() <= 0) {
            throw ApiException.badRequest("Le bon d'enlèvement " + enl.getNumero() + " est déjà entièrement chargé");
        }
        if (qte.compareTo(reste) > 0) {
            throw ApiException.badRequest("Tonnage supérieur au reste à charger sur le bon d'enlèvement "
                    + enl.getNumero() + " (reste : " + tonnes(reste) + ")");
        }
        c.setDateChargement(req.dateChargement());
        c.setNumero(numero);
        c.setEnlevement(enl);
        Camion camion = req.camionId() == null ? null
                : camionRepo.findById(req.camionId()).orElseThrow(() -> ApiException.notFound("Camion"));
        c.setCamion(camion);
        String tete = camion != null ? camion.getPlaqueTete() : req.plaqueTete();
        if (tete == null || tete.isBlank()) {
            throw ApiException.badRequest("Choisissez un camion ou saisissez la plaque du camion-tracteur");
        }
        c.setPlaqueTete(tete.trim().toUpperCase());
        String remorque = camion != null && (req.plaqueRemorque() == null || req.plaqueRemorque().isBlank())
                ? camion.getPlaqueRemorque() : req.plaqueRemorque();
        c.setPlaqueRemorque(remorque == null || remorque.isBlank() ? null : remorque.trim().toUpperCase());
        c.setLieuChargement(req.lieuChargement() == null || req.lieuChargement().isBlank()
                ? enl.getLieuChargement() : req.lieuChargement().trim());
        c.setDestination(req.destination() == null || req.destination().isBlank()
                ? enl.getDestination() : req.destination().trim());
        c.setChauffeurNom(blankToNull(req.chauffeurNom()));
        c.setChauffeurContact(blankToNull(req.chauffeurContact()));
        c.setNumeroPesee(blankToNull(req.numeroPesee()));
        c.setDateExpiration(req.dateExpiration());
        c.setQuantite(qte);
        c.setPrixTransportTonne(Money.nz(req.prixTransportTonne()));
        c.setMontantTransport(Money.mul(qte, c.getPrixTransportTonne()));
        c = chargementRepo.save(c);
        return toDto(c);
    }

    @Transactional
    public void deleteChargement(Long id) {
        chargementRepo.delete(findChargement(id));
    }

    private BonChargement findChargement(Long id) {
        return chargementRepo.findById(id).orElseThrow(() -> ApiException.notFound("Bon de chargement"));
    }

    private ChargementDto toDto(BonChargement c) {
        BonEnlevement e = c.getEnlevement();
        return new ChargementDto(c.getId(), c.getDateChargement(), c.getNumero(), new Ref(e.getId(), e.getNumero()),
                new Ref(e.getCommande().getId(), e.getCommande().getNumero()),
                c.getCamion() == null ? null : new Ref(c.getCamion().getId(), c.getCamion().getPlaqueTete()),
                c.getPlaqueTete(), c.getPlaqueRemorque(), c.getLieuChargement(), c.getDestination(),
                c.getChauffeurNom(), c.getChauffeurContact(), c.getNumeroPesee(), c.getDateExpiration(),
                c.getQuantite(), c.getPrixTransportTonne(), c.getMontantTransport(), e.getClient().getNom(),
                c.getCreatedBy());
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String tonnes(BigDecimal t) {
        return t.stripTrailingZeros().toPlainString() + " t";
    }

    // ================================================================= situation fin du mois

    @Transactional(readOnly = true)
    public SituationVente situation(Periode p) {
        List<BonEnlevement> enl = enlevementRepo.search(p.debut(), p.fin());
        Map<String, BigDecimal[]> regions = new TreeMap<>();
        BigDecimal tonnage = BigDecimal.ZERO;
        BigDecimal ca = BigDecimal.ZERO;
        BigDecimal transport = BigDecimal.ZERO;
        List<EtatTransportLigne> etat = new ArrayList<>();
        for (BonEnlevement e : enl) {
            String region = e.getRegion() == null || e.getRegion().isBlank() ? "Non renseignée" : e.getRegion();
            BigDecimal[] acc = regions.computeIfAbsent(region, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            acc[0] = acc[0].add(e.getQuantite());
            acc[1] = acc[1].add(e.getMontant());
            tonnage = tonnage.add(e.getQuantite());
            ca = ca.add(e.getMontant());
        }
        // Transport : un bon de chargement = un camion, daté du jour du chargement (état mensuel CIMCO).
        List<BonChargement> chs = chargementRepo.search(p.debut(), p.fin());
        for (BonChargement ch : chs) {
            BonEnlevement e = ch.getEnlevement();
            transport = transport.add(Money.nz(ch.getMontantTransport()));
            String plaque = ch.getPlaqueTete() + (ch.getPlaqueRemorque() == null ? "" : " / " + ch.getPlaqueRemorque());
            etat.add(new EtatTransportLigne(e.getDateEnlevement(), ch.getDateChargement(), e.getNumero(),
                    ch.getNumero(), plaque, ch.getDestination(), ch.getChauffeurNom(), ch.getQuantite(),
                    ch.getPrixTransportTonne(), ch.getMontantTransport()));
        }
        etat.sort(Comparator.comparing(EtatTransportLigne::dateChargement));
        List<TonnageRegion> parRegion = regions.entrySet().stream()
                .map(en -> new TonnageRegion(en.getKey(), en.getValue()[0], en.getValue()[1],
                        Money.div(en.getValue()[1], en.getValue()[0])))
                .sorted(Comparator.comparing(TonnageRegion::tonnage).reversed())
                .toList();
        List<BonCommande> cmds = commandeRepo.search(p.debut(), p.fin());
        BigDecimal montantCmd = cmds.stream().map(BonCommande::getMontant).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal qteCmd = cmds.stream().map(BonCommande::getQuantite).reduce(BigDecimal.ZERO, BigDecimal::add);

        // Marge brute estimée : CA - coût d'achat des tonnes vendues (prix unitaire de la commande) - transport
        BigDecimal coutAchat = enl.stream()
                .map(e -> Money.mul(e.getQuantite(),
                        Money.div(e.getCommande().getMontant(), e.getCommande().getQuantite())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new SituationVente(p.debut(), p.fin(), tonnage, ca, Money.div(ca, tonnage),
                Money.nz(versementRepo.total(p.debut(), p.fin())), montantCmd, qteCmd, transport,
                ca.subtract(coutAchat).subtract(transport), parRegion, etat, parMois(p, enl, cmds, chs));
    }

    /** Détail mois par mois, seulement quand la période couvre plusieurs mois. */
    private List<VenteDtos.MoisVente> parMois(Periode p, List<BonEnlevement> enl, List<BonCommande> cmds,
                                              List<BonChargement> chs) {
        java.time.YearMonth debut = java.time.YearMonth.from(p.debut());
        java.time.YearMonth fin = java.time.YearMonth.from(p.fin());
        if (!fin.isAfter(debut)) {
            return List.of();
        }
        List<VenteDtos.MoisVente> lignes = new ArrayList<>();
        for (java.time.YearMonth m = debut; !m.isAfter(fin); m = m.plusMonths(1)) {
            final java.time.YearMonth mois = m;
            BigDecimal t = BigDecimal.ZERO, ca = BigDecimal.ZERO, achat = BigDecimal.ZERO, tr = BigDecimal.ZERO;
            for (BonEnlevement e : enl) {
                if (!java.time.YearMonth.from(e.getDateEnlevement()).equals(mois)) continue;
                BonCommande c = e.getCommande();
                t = t.add(e.getQuantite());
                ca = ca.add(e.getMontant());
                achat = achat.add(Money.mul(e.getQuantite(), Money.div(c.getMontant(), c.getQuantite())));
            }
            for (BonChargement ch : chs) {
                if (java.time.YearMonth.from(ch.getDateChargement()).equals(mois)) {
                    tr = tr.add(Money.nz(ch.getMontantTransport()));
                }
            }
            BigDecimal montantCmd = BigDecimal.ZERO, qteCmd = BigDecimal.ZERO;
            for (BonCommande c : cmds) {
                if (!java.time.YearMonth.from(c.getDateCommande()).equals(mois)) continue;
                montantCmd = montantCmd.add(c.getMontant());
                qteCmd = qteCmd.add(c.getQuantite());
            }
            BigDecimal verse = Money.nz(versementRepo.total(mois.atDay(1), mois.atEndOfMonth()));
            lignes.add(new VenteDtos.MoisVente(mois.toString(), t, ca, achat, tr, ca.subtract(achat).subtract(tr),
                    verse, montantCmd, qteCmd));
        }
        return lignes;
    }
}
