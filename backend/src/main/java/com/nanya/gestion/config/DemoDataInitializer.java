package com.nanya.gestion.config;

import com.nanya.gestion.referentiel.Camion;
import com.nanya.gestion.referentiel.CamionRepository;
import com.nanya.gestion.referentiel.Client;
import com.nanya.gestion.referentiel.ClientRepository;
import com.nanya.gestion.referentiel.Intermediaire;
import com.nanya.gestion.referentiel.IntermediaireRepository;
import com.nanya.gestion.rh.Conge;
import com.nanya.gestion.rh.Employe;
import com.nanya.gestion.rh.EmployeRepository;
import com.nanya.gestion.rh.RhDtos.AvanceRequest;
import com.nanya.gestion.rh.RhDtos.BulletinDto;
import com.nanya.gestion.rh.RhDtos.CongeRequest;
import com.nanya.gestion.rh.RhDtos.PaiementRequest;
import com.nanya.gestion.rh.RhService;
import com.nanya.gestion.security.AppUser;
import com.nanya.gestion.security.AppUserRepository;
import com.nanya.gestion.security.Role;
import com.nanya.gestion.transport.DepenseCamion;
import com.nanya.gestion.transport.TransportDtos.ChargeDto;
import com.nanya.gestion.transport.TransportDtos.DepenseRequest;
import com.nanya.gestion.transport.TransportDtos.IncidentRequest;
import com.nanya.gestion.transport.TransportDtos.RecetteDto;
import com.nanya.gestion.transport.TransportDtos.VoyageDto;
import com.nanya.gestion.transport.TransportDtos.VoyageRequest;
import com.nanya.gestion.transport.TransportService;
import com.nanya.gestion.transport.Voyage;
import com.nanya.gestion.transport.Voyage.ChargeType;
import com.nanya.gestion.tresorerie.MouvementTresorerie.CompteTresorerie;
import com.nanya.gestion.tresorerie.MouvementTresorerie.Sens;
import com.nanya.gestion.tresorerie.TresorerieService;
import com.nanya.gestion.tresorerie.TresorerieService.MouvementRequest;
import com.nanya.gestion.vente.VenteDtos.EnlevementDto;
import com.nanya.gestion.vente.VenteDtos.ChargementRequest;
import com.nanya.gestion.vente.VenteDtos.CommandeDto;
import com.nanya.gestion.vente.VenteDtos.CommandeRequest;
import com.nanya.gestion.vente.VenteDtos.EnlevementRequest;
import com.nanya.gestion.vente.VenteDtos.VersementDto;
import com.nanya.gestion.vente.VenteDtos.VersementRequest;
import com.nanya.gestion.vente.VenteService;
import com.nanya.gestion.vente.Versement;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Jeu de données de démonstration (profil "demo" uniquement). */
@Component
@Order(2)
@ConditionalOnProperty(name = "nanya.demo-data", havingValue = "true")
@RequiredArgsConstructor
public class DemoDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final CamionRepository camions;
    private final ClientRepository clients;
    private final IntermediaireRepository intermediaires;
    private final EmployeRepository employes;
    private final TransportService transport;
    private final VenteService ventes;
    private final RhService rh;
    private final TresorerieService tresorerie;
    private final com.nanya.gestion.vente.PrixStandardRepository prixStandard;

    private final Random rnd = new Random(42);

    @Override
    public void run(ApplicationArguments args) {
        if (camions.count() > 0) {
            return;
        }
        log.info("Chargement des données de démonstration...");
        user("caisse", "Afi MENSAH", Role.CAISSIERE);
        user("logistique", "Kodjo AGBEKO", Role.LOGISTICIEN);
        user("compta", "Yawa KOFFI", Role.COMPTABLE);
        user("daf", "Edem LAWSON", Role.DAF);
        user("operation", "Komi ADJAHO", Role.RESP_OPERATION);
        user("gerant", "Nana AMEGAN", Role.GERANT);

        List<Camion> parc = List.of(camion("TG 4521 BC", "TG 1187 AR"), camion("TG 7810 BD", "TG 2290 AR"),
                camion("TG 3305 BE", "TG 3341 AS"), camion("TG 9902 BF", "TG 4410 AS"));
        List<Client> cl = List.of(client("Quincaillerie Le Bâtisseur", "Maritime"), client("Ets KOUMA & Fils", "Plateaux"),
                client("SOTRACOM Kara", "Kara"), client("Dépôt Central Atakpamé", "Plateaux"),
                client("BTP Savanes", "Savanes"));
        Intermediaire inter = intermediaire("Abdou TRAORE");
        intermediaire("Moussa DIALLO");

        List<Employe> chauffeurs = new ArrayList<>();
        chauffeurs.add(employe("AKAKPO", "Yao", "Chauffeur poids lourd", Employe.Departement.TRANSPORT, 150000, true));
        chauffeurs.add(employe("DOGBE", "Kossi", "Chauffeur poids lourd", Employe.Departement.TRANSPORT, 150000, true));
        chauffeurs.add(employe("SOSSOU", "Mawuli", "Chauffeur poids lourd", Employe.Departement.TRANSPORT, 145000, true));
        chauffeurs.add(employe("TCHALLA", "Essowè", "Chauffeur poids lourd", Employe.Departement.TRANSPORT, 145000, true));
        employe("MENSAH", "Afi", "Caissière", Employe.Departement.COMPTABILITE, 180000, false);
        employe("AGBEKO", "Kodjo", "Logisticien", Employe.Departement.LOGISTIQUE, 250000, false);
        employe("KOFFI", "Yawa", "Comptable", Employe.Departement.COMPTABILITE, 300000, false);
        employe("ATTISSO", "Délali", "Mécanicien", Employe.Departement.MAINTENANCE, 160000, false);

        tresorerie.create(new MouvementRequest(YearMonth.now().minusMonths(6).atDay(1), CompteTresorerie.BANQUE,
                Sens.ENTREE, new BigDecimal("25000000"), "Apport en capital", "101", "Associés", "APPORT-01"));
        tresorerie.create(new MouvementRequest(YearMonth.now().minusMonths(6).atDay(2), CompteTresorerie.CAISSE,
                Sens.ENTREE, new BigDecimal("3000000"), "Alimentation caisse", "585", null, "VIR-CAISSE-01"));

        com.nanya.gestion.vente.PrixStandard ps = new com.nanya.gestion.vente.PrixStandard();
        ps.setDateEffet(YearMonth.now().minusMonths(6).atDay(1));
        ps.setPrixTonne(new BigDecimal("87000"));
        ps.setObservations("Prix fixé par l'État (démo)");
        prixStandard.save(ps);

        YearMonth courant = YearMonth.now();
        int numBon = 1;
        for (int m = 5; m >= 0; m--) {
            YearMonth ym = courant.minusMonths(m);
            int maxDay = m == 0 ? Math.max(1, LocalDate.now().getDayOfMonth()) : ym.lengthOfMonth();

            // ---- transport
            for (int i = 0; i < parc.size(); i++) {
                Camion c = parc.get(i);
                Employe ch = chauffeurs.get(i);
                int tours = 3 + rnd.nextInt(3);
                for (int t = 0; t < tours; t++) {
                    LocalDate d = ym.atDay(1 + rnd.nextInt(maxDay));
                    Voyage.Type type = Voyage.Type.values()[rnd.nextInt(3)];
                    voyage(type, c, ch, d, cl.get(rnd.nextInt(cl.size())), inter, rnd.nextInt(6) > 0);
                }
                transport.saveDepense(null, new DepenseRequest(ym.atDay(Math.min(maxDay, 10)), c.getId(),
                        DepenseCamion.Categorie.VIDANGE, "Vidange moteur", amount(80000, 120000), "Garage Central", null, null));
                if (rnd.nextBoolean()) {
                    transport.saveDepense(null, new DepenseRequest(ym.atDay(Math.min(maxDay, 15)), c.getId(),
                            DepenseCamion.Categorie.PIECES_RECHANGE, "Plaquettes de frein", amount(60000, 250000),
                            "Auto Pièces Lomé", null, CompteTresorerie.BANQUE));
                }
            }
            if (rnd.nextBoolean()) {
                Camion c = parc.get(rnd.nextInt(parc.size()));
                transport.saveIncident(null, new IncidentRequest(ym.atDay(Math.min(maxDay, 12)), c.getId(), null,
                        "Axe Lomé - Atakpamé", "Crevaison", "Remplacement de deux pneus", amount(90000, 180000)));
            }

            // ---- ventes
            for (int k = 0; k < 2; k++) {
                LocalDate d = ym.atDay(Math.min(maxDay, 2 + k * 12));
                BigDecimal montant = new BigDecimal(20_000_000 + rnd.nextInt(10) * 1_000_000);
                VersementDto v = ventes.saveVersement(null, new VersementRequest(d,
                        k == 0 ? Versement.TypeVersement.VIREMENT : Versement.TypeVersement.CHEQUE,
                        "TG005 01010 0012345678", "CIMTOGO", "Gérant", "Nana AMEGAN",
                        "VRS-" + ym + "-" + (k + 1), montant, null));
                BigDecimal qte = montant.divide(new BigDecimal("72000"), 0, java.math.RoundingMode.DOWN);
                CommandeDto cmd = ventes.saveCommande(null, new CommandeRequest(d, null, v.id(),
                        "Ciment CPJ 42.5 - sac 50 kg", qte, montant, null));
                // Circuit CIMCO : bon de commande -> bons d'enlèvement (45 t) -> un bon de chargement par camion
                String[][] regions = {{"Savanes", "Dapaong"}, {"Kara", "Kara"}, {"Plateaux", "Atakpamé"}, {"Centrale", "Sokodé"}};
                BigDecimal reste = qte;
                for (int b = 0; b < 4 && reste.compareTo(new BigDecimal("45")) >= 0; b++) {
                    Camion c = parc.get(rnd.nextInt(parc.size()));
                    LocalDate de = d.plusDays(1 + b);
                    if (de.isAfter(LocalDate.now())) de = LocalDate.now();
                    String[] zone = regions[rnd.nextInt(regions.length)];
                    Client client = cl.get(rnd.nextInt(cl.size()));
                    BigDecimal q = new BigDecimal("45");
                    EnlevementDto enl = ventes.saveEnlevement(null, new EnlevementRequest(de,
                            String.valueOf(2500051000L + numBon * 10 + b), cmd.id(), "CPJ 45 SAC 50 KG KRAFT", "Kraft", q,
                            zone[0], zone[1], "LOME", client.getId(), null, new BigDecimal(85000 + rnd.nextInt(6) * 1000)));
                    ventes.saveChargement(null, new ChargementRequest(de, String.valueOf(4500226000L + numBon * 10 + b),
                            enl.id(), c.getId(), null, null, "LOME", zone[1], c.getChauffeurAttitre(), null,
                            null, de, q, new BigDecimal("6000")));
                    reste = reste.subtract(q);
                }
                numBon++;
            }

            // ---- encaissements clients et alimentation de la caisse
            LocalDate fm = ym.atDay(maxDay);
            BigDecimal caVentes = ventes.situation(com.nanya.gestion.common.Periode.ofMonth(ym)).chiffreAffaires();
            BigDecimal caTransport = transport.situation(com.nanya.gestion.common.Periode.ofMonth(ym)).recettes();
            BigDecimal encaisse = caVentes.add(caTransport).multiply(new BigDecimal("0.9"))
                    .setScale(0, java.math.RoundingMode.DOWN);
            tresorerie.create(new MouvementRequest(fm, CompteTresorerie.BANQUE, Sens.ENTREE, encaisse,
                    "Règlements clients " + ym, "411", "Clients divers", "ENC-" + ym));
            tresorerie.create(new MouvementRequest(ym.atDay(1), CompteTresorerie.BANQUE, Sens.SORTIE,
                    new BigDecimal("8000000"), "Retrait pour alimentation caisse", "585", null, "RET-" + ym));
            tresorerie.create(new MouvementRequest(ym.atDay(1), CompteTresorerie.CAISSE, Sens.ENTREE,
                    new BigDecimal("8000000"), "Alimentation caisse depuis banque", "585", null, "RET-" + ym));

            // ---- RH : paie des mois écoulés
            if (m >= 1) {
                rh.saveAvance(null, new AvanceRequest(chauffeurs.get(rnd.nextInt(4)).getId(), ym.atDay(10),
                        new BigDecimal("30000"), ym.toString(), CompteTresorerie.CAISSE, "Avance sur salaire"));
                List<BulletinDto> bs = rh.generer(ym.toString());
                rh.validerMois(ym.toString());
                for (BulletinDto b : bs) {
                    rh.payer(b.id(), new PaiementRequest(ym.atEndOfMonth(), CompteTresorerie.BANQUE));
                }
            }
        }
        rh.saveConge(null, new CongeRequest(chauffeurs.get(1).getId(), Conge.Type.ANNUEL,
                LocalDate.now().plusDays(7), LocalDate.now().plusDays(20), "Congé annuel"));
        log.info("Données de démonstration chargées.");
    }

    private void voyage(Voyage.Type type, Camion c, Employe ch, LocalDate d, Client client, Intermediaire inter,
                        boolean recus) {
        BigDecimal qte = new BigDecimal(30 + rnd.nextInt(15));
        List<RecetteDto> recettes;
        List<ChargeDto> charges = new ArrayList<>();
        String chargement;
        String dechargement;
        Voyage.Portee portee;
        switch (type) {
            case CIMENT -> {
                chargement = "CIMTOGO Lomé";
                dechargement = rnd.nextBoolean() ? "Kara" : "Atakpamé";
                portee = Voyage.Portee.LOCAL;
                recettes = List.of(new RecetteDto("Transport ciment", qte, new BigDecimal(9500), null));
                charges.add(new ChargeDto(ChargeType.CARBURANT, null, amount(150000, 220000)));
                charges.add(new ChargeDto(ChargeType.PEAGE, null, new BigDecimal(12000)));
                charges.add(new ChargeDto(ChargeType.DSR, null, new BigDecimal(5000)));
            }
            case MARCHANDISE_RETOUR -> {
                chargement = "Kara";
                dechargement = "Lomé port";
                portee = Voyage.Portee.LOCAL;
                recettes = List.of(new RecetteDto("Marchandises retour", qte, new BigDecimal(7000), null));
                charges.add(new ChargeDto(ChargeType.UNATROT, null, new BigDecimal(10000)));
                charges.add(new ChargeDto(ChargeType.DSR, null, new BigDecimal(5000)));
                charges.add(new ChargeDto(ChargeType.COMMISSION, null, new BigDecimal(25000)));
                charges.add(new ChargeDto(ChargeType.CARBURANT, null, amount(120000, 180000)));
            }
            default -> {
                chargement = "Port de Lomé";
                dechargement = rnd.nextBoolean() ? "Ouagadougou" : "Niamey";
                portee = Voyage.Portee.INTER;
                recettes = List.of(new RecetteDto("Fret Lomé - " + dechargement, qte, new BigDecimal(28000), null));
                charges.add(new ChargeDto(ChargeType.CBC, null, new BigDecimal(35000)));
                charges.add(new ChargeDto(ChargeType.UNATROT, null, new BigDecimal(15000)));
                charges.add(new ChargeDto(ChargeType.CARNET, null, new BigDecimal(20000)));
                charges.add(new ChargeDto(ChargeType.COMMISSION, null, new BigDecimal(50000)));
                charges.add(new ChargeDto(ChargeType.PEAGE, null, new BigDecimal(45000)));
                charges.add(new ChargeDto(ChargeType.CARBURANT, null, amount(450000, 600000)));
                charges.add(new ChargeDto(ChargeType.FORMALITES_DECHARGEMENT, null, new BigDecimal(30000)));
            }
        }
        LocalDate retour = d.plusDays(portee == Voyage.Portee.INTER ? 7 : 2);
        Voyage.Statut statut = retour.isAfter(LocalDate.now()) ? Voyage.Statut.EN_COURS : Voyage.Statut.TERMINE;
        VoyageDto v = transport.saveVoyage(null, new VoyageRequest(type, portee, statut, c.getId(), ch.getId(), d,
                statut == Voyage.Statut.TERMINE ? retour : null, chargement, dechargement, client.getId(),
                type == Voyage.Type.MARCHANDISE_RETOUR ? inter.getId() : null, recettes, charges, recus,
                recus ? null : "Reçu péage et ticket DSR", null));
        if (v == null) {
            throw new IllegalStateException("voyage non créé");
        }
    }

    private BigDecimal amount(int min, int max) {
        return new BigDecimal((min + rnd.nextInt(max - min)) / 1000 * 1000);
    }

    private void user(String username, String nom, Role role) {
        AppUser u = new AppUser();
        u.setUsername(username);
        u.setNomComplet(nom);
        u.setRole(role);
        u.setPasswordHash(encoder.encode("nanya123"));
        users.save(u);
    }

    private Camion camion(String tete, String remorque) {
        Camion c = new Camion();
        c.setPlaqueTete(tete);
        c.setPlaqueRemorque(remorque);
        c.setMarque(rnd.nextBoolean() ? "Mercedes-Benz" : "Renault Trucks");
        c.setModele(rnd.nextBoolean() ? "Actros 3340" : "Kerax 440");
        c.setCapaciteTonnes(new BigDecimal(45));
        return camions.save(c);
    }

    private Client client(String nom, String region) {
        Client c = new Client();
        c.setNom(nom);
        c.setRegion(region);
        c.setTelephone("+228 90 " + (10 + rnd.nextInt(89)) + " " + (10 + rnd.nextInt(89)) + " " + (10 + rnd.nextInt(89)));
        return clients.save(c);
    }

    private Intermediaire intermediaire(String nom) {
        Intermediaire i = new Intermediaire();
        i.setNom(nom);
        i.setTelephone("+228 91 00 00 0" + rnd.nextInt(9));
        return intermediaires.save(i);
    }

    private Employe employe(String nom, String prenom, String poste, Employe.Departement dep, int salaire,
                            boolean chauffeur) {
        Employe e = new Employe();
        e.setMatricule(rh.nextMatricule());
        e.setNom(nom);
        e.setPrenom(prenom);
        e.setPoste(poste);
        e.setDepartement(dep);
        e.setTypeContrat(Employe.TypeContrat.CDI);
        e.setDateEmbauche(LocalDate.now().minusYears(1 + rnd.nextInt(5)));
        e.setSalaireBase(new BigDecimal(salaire));
        e.setPrimesFixes(new BigDecimal(chauffeur ? 25000 : 15000));
        e.setChauffeur(chauffeur);
        e.setSexe(prenom.equals("Afi") || prenom.equals("Yawa") ? "F" : "M");
        e.setTelephone("+228 92 " + (10 + rnd.nextInt(89)) + " " + (10 + rnd.nextInt(89)) + " " + (10 + rnd.nextInt(89)));
        e.setNumeroCnss("CNSS-" + (100000 + rnd.nextInt(899999)));
        Employe saved = employes.save(e);
        if (chauffeur) {
            camions.findAll().stream().filter(c -> c.getChauffeurAttitre() == null).findFirst().ifPresent(c -> {
                c.setChauffeurAttitre(saved.getNomComplet());
                camions.save(c);
            });
        }
        return saved;
    }
}
