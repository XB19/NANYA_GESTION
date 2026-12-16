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
        int max = 0;
        for (String n : commandeRepo.numerosLike("%" + suffixe)) {
            String tete = n.substring(0, n.length() - suffixe.length());
            if (tete.matches("\\d{1,6}")) max = Math.max(max, Integer.parseInt(tete));
        }
        return String.format("%03d", max + 1) + suffixe;
    }

    @Transactional
    public void deleteCommande(Long id) {
        BonCommande c = findCommande(id);
        if (chargementRepo.existsByCommandeId(id)) {
            throw ApiException.badRequest("Ce bon de commande possède des bons de chargement");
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

    // ================================================================= bons de chargement

    @Transactional(readOnly = true)
    public List<ChargementDto> chargements(Periode p) {
        List<BonChargement> list = p == null ? chargementRepo.findAllWithCommande()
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
        c.setDateChargement(req.dateChargement());
        c.setNumero(numero);
        c.setCommande(findCommande(req.commandeId()));
        Camion camion = req.camionId() == null ? null
                : camionRepo.findById(req.camionId()).orElseThrow(() -> ApiException.notFound("Camion"));
        c.setCamion(camion);
        String tete = camion != null ? camion.getPlaqueTete() : req.plaqueTete();
        if (tete == null || tete.isBlank()) {
            throw ApiException.badRequest("Choisissez un camion ou saisissez la plaque de la tête");
        }
        c.setPlaqueTete(tete.trim().toUpperCase());
        String remorque = camion != null && (req.plaqueRemorque() == null || req.plaqueRemorque().isBlank())
                ? camion.getPlaqueRemorque() : req.plaqueRemorque();
        c.setPlaqueRemorque(remorque == null ? null : remorque.trim().toUpperCase());
        c.setLieuChargement(req.lieuChargement());
        c.setDestination(req.destination());
        c.setChauffeurNom(req.chauffeurNom());
        c.setPrixTransportTonne(Money.nz(req.prixTransportTonne()));
        c = chargementRepo.save(c);
        // Le prix de transport a pu changer : mise à jour des enlèvements liés
        for (BonEnlevement e : enlevementRepo.findByChargementId(c.getId())) {
            e.setMontantTransport(Money.mul(e.getQuantite(), c.getPrixTransportTonne()));
        }
        return toDto(c);
    }

    @Transactional
    public void deleteChargement(Long id) {
        BonChargement c = findChargement(id);
        if (enlevementRepo.existsByChargementId(id)) {
            throw ApiException.badRequest("Ce bon de chargement possède des bons d'enlèvement");
        }
        chargementRepo.delete(c);
    }

    private BonChargement findChargement(Long id) {
        return chargementRepo.findById(id).orElseThrow(() -> ApiException.notFound("Bon de chargement"));
    }

    private ChargementDto toDto(BonChargement c) {
        return new ChargementDto(c.getId(), c.getDateChargement(), c.getNumero(),
                new Ref(c.getCommande().getId(), c.getCommande().getNumero()),
                c.getCamion() == null ? null : new Ref(c.getCamion().getId(), c.getCamion().getPlaqueTete()),
                c.getPlaqueTete(), c.getPlaqueRemorque(), c.getLieuChargement(), c.getDestination(),
                c.getChauffeurNom(), c.getPrixTransportTonne(),
                Money.nz(enlevementRepo.quantiteParChargement(c.getId())), c.getCreatedBy());
    }

    // ================================================================= bons d'enlèvement

    @Transactional(readOnly = true)
    public List<EnlevementDto> enlevements(Periode p) {
        return enlevementRepo.search(p.debut(), p.fin()).stream().map(this::toDto).toList();
    }

    @Transactional
    public EnlevementDto saveEnlevement(Long id, EnlevementRequest req) {
        BonEnlevement e = id == null ? new BonEnlevement()
                : enlevementRepo.findById(id).orElseThrow(() -> ApiException.notFound("Bon d'enlèvement"));
        String numero = req.numero().trim();
        if (!numero.equals(e.getNumero()) && enlevementRepo.existsByNumero(numero)) {
            throw ApiException.conflict("Le bon d'enlèvement " + numero + " existe déjà");
        }
        BonChargement ch = findChargement(req.chargementId());
        BonCommande cmd = ch.getCommande();
        BigDecimal dejaEnleve = Money.nz(enlevementRepo.quantiteEnleveeParCommande(cmd.getId()));
        if (e.getId() != null && e.getChargement().getCommande().getId().equals(cmd.getId())) {
            dejaEnleve = dejaEnleve.subtract(e.getQuantite());
        }
        if (dejaEnleve.add(req.quantite()).compareTo(cmd.getQuantite()) > 0) {
            throw ApiException.badRequest("Quantité supérieure au reste à enlever sur le bon de commande "
                    + cmd.getNumero() + " (reste : " + cmd.getQuantite().subtract(dejaEnleve).stripTrailingZeros().toPlainString() + " t)");
        }
        Client client = tiers.client(req.clientId(), req.clientNom());
        if (client == null) {
            throw ApiException.badRequest("Client obligatoire");
        }
        e.setDateEnlevement(req.dateEnlevement());
        e.setNumero(numero);
        e.setChargement(ch);
        e.setQuantite(req.quantite());
        e.setClient(client);
        e.setRegion(req.region() == null || req.region().isBlank() ? client.getRegion() : req.region().trim());
        e.setTypeSac(req.typeSac());
        e.setPrixLivre(req.prixLivre());
        e.setMontant(Money.mul(req.quantite(), req.prixLivre()));
        e.setMontantTransport(Money.mul(req.quantite(), ch.getPrixTransportTonne()));
        e = enlevementRepo.save(e);

        compta.postAuto(SRC_ENLEVEMENT, e.getId(), e.getDateEnlevement(), JournalCode.VENTES, e.getNumero(),
                "Vente " + e.getQuantite().stripTrailingZeros().toPlainString() + " t - " + client.getNom(),
                List.of(new LigneRequest("411", null, e.getMontant(), null),
                        new LigneRequest("701", null, null, e.getMontant())));
        return toDto(e);
    }

    @Transactional
    public void deleteEnlevement(Long id) {
        BonEnlevement e = enlevementRepo.findById(id).orElseThrow(() -> ApiException.notFound("Bon d'enlèvement"));
        compta.deleteAuto(SRC_ENLEVEMENT, id);
        enlevementRepo.delete(e);
    }

    private EnlevementDto toDto(BonEnlevement e) {
        BonChargement ch = e.getChargement();
        return new EnlevementDto(e.getId(), e.getDateEnlevement(), e.getNumero(), new Ref(ch.getId(), ch.getNumero()),
                new Ref(ch.getCommande().getId(), ch.getCommande().getNumero()), e.getQuantite(),
                new Ref(e.getClient().getId(), e.getClient().getNom()), e.getRegion(), e.getTypeSac(),
                e.getPrixLivre(), e.getMontant(), e.getMontantTransport(), ch.getPlaqueTete(), ch.getDestination(),
                e.getCreatedBy());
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
            transport = transport.add(Money.nz(e.getMontantTransport()));
            BonChargement ch = e.getChargement();
            String plaque = ch.getPlaqueTete() + (ch.getPlaqueRemorque() == null ? "" : " / " + ch.getPlaqueRemorque());
            etat.add(new EtatTransportLigne(e.getDateEnlevement(), ch.getDateChargement(), e.getNumero(), plaque,
                    ch.getDestination(), ch.getChauffeurNom(), e.getQuantite(), ch.getPrixTransportTonne(),
                    e.getMontantTransport()));
        }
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
                        Money.div(e.getChargement().getCommande().getMontant(), e.getChargement().getCommande().getQuantite())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new SituationVente(p.debut(), p.fin(), tonnage, ca, Money.div(ca, tonnage),
                Money.nz(versementRepo.total(p.debut(), p.fin())), montantCmd, qteCmd, transport,
                ca.subtract(coutAchat).subtract(transport), parRegion, etat, parMois(p, enl, cmds));
    }

    /** Détail mois par mois, seulement quand la période couvre plusieurs mois. */
    private List<VenteDtos.MoisVente> parMois(Periode p, List<BonEnlevement> enl, List<BonCommande> cmds) {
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
                BonCommande c = e.getChargement().getCommande();
                t = t.add(e.getQuantite());
                ca = ca.add(e.getMontant());
                tr = tr.add(Money.nz(e.getMontantTransport()));
                achat = achat.add(Money.mul(e.getQuantite(), Money.div(c.getMontant(), c.getQuantite())));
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
