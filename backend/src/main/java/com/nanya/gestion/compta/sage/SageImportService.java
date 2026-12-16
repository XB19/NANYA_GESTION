package com.nanya.gestion.compta.sage;

import com.nanya.gestion.common.ApiException;
import com.nanya.gestion.compta.ComptaService;
import com.nanya.gestion.compta.CompteComptable;
import com.nanya.gestion.compta.CompteComptableRepository;
import com.nanya.gestion.compta.EcritureDtos.LigneRequest;
import com.nanya.gestion.compta.EcritureRepository;
import com.nanya.gestion.compta.JournalCode;
import com.nanya.gestion.compta.sage.SageDtos.Analyse;
import com.nanya.gestion.compta.sage.SageDtos.CompteSage;
import com.nanya.gestion.compta.sage.SageDtos.EcritureSage;
import com.nanya.gestion.compta.sage.SageDtos.ImportDto;
import com.nanya.gestion.compta.sage.SageDtos.JournalSage;
import com.nanya.gestion.compta.sage.SageDtos.LigneSage;
import com.nanya.gestion.compta.sage.SageDtos.Options;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Import de rapports Sage dans la comptabilité NANYA, en deux temps : analyse (aperçu, correspondance des
 * comptes et des journaux proposée), puis import avec les choix de l'utilisateur. Le fichier est relu à
 * l'import : c'est toujours le serveur qui interprète les données.
 */
@Service
@RequiredArgsConstructor
public class SageImportService {

    public static final String SOURCE = "SAGE";

    private static final int APERCU_MAX = 100;
    private static final Pattern NUMERO_NANYA = Pattern.compile("^[1-9][0-9]{1,9}$");
    private static final DateTimeFormatter JJ_MM_AAAA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ImportSageRepository importRepo;
    private final CompteComptableRepository compteRepo;
    private final EcritureRepository ecritureRepo;
    private final ComptaService compta;

    private record Fichier(String nom, byte[] data, String empreinte) {
    }

    private record Preparation(Fichier fichier, SageAnalyseur.Resultat resultat, Map<String, CompteSage> comptes) {
    }

    // ------------------------------------------------------------------ analyse

    @Transactional(readOnly = true)
    public Analyse analyser(MultipartFile file, Options options) {
        Preparation p = preparer(file, options);
        SageAnalyseur.Resultat r = p.resultat();
        List<EcritureSage> ecritures = r.ecritures();

        Map<String, Integer> parJournal = new LinkedHashMap<>();
        ecritures.forEach(e -> parJournal.merge(e.journal(), 1, Integer::sum));
        List<JournalSage> journaux = parJournal.entrySet().stream()
                .map(en -> new JournalSage(en.getKey(), en.getValue(), SageAnalyseur.journal(en.getKey()))).toList();

        BigDecimal td = ecritures.stream().map(EcritureSage::debit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tc = ecritures.stream().map(EcritureSage::credit).reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDate min = ecritures.stream().map(EcritureSage::date).min(Comparator.naturalOrder()).orElse(null);
        LocalDate max = ecritures.stream().map(EcritureSage::date).max(Comparator.naturalOrder()).orElse(null);
        int desequilibrees = (int) ecritures.stream().filter(e -> !e.equilibree()).count();
        int nbLignes = ecritures.stream().mapToInt(e -> e.lignes().size()).sum();

        List<String> avert = new ArrayList<>(r.avertissements());
        if (desequilibrees > 0) {
            avert.add(desequilibrees + " écriture(s) déséquilibrée(s) (débit différent du crédit) : vérifiez la colonne "
                    + "« N° pièce » ou importez seulement les écritures équilibrées.");
        }
        long existantes = min == null ? 0 : ecritureRepo.countByDateEcritureBetweenAndSourceNot(min, max, SOURCE);
        if (existantes > 0) {
            avert.add("NANYA contient déjà " + existantes + " écriture(s) du " + min.format(JJ_MM_AAAA) + " au "
                    + max.format(JJ_MM_AAAA) + " : si ces opérations y ont déjà été saisies, l'import les comptera deux fois.");
        }
        ImportDto deja = importRepo.findFirstByEmpreinte(p.fichier().empreinte()).map(ImportDto::from).orElse(null);
        if (deja != null) {
            avert.add("Ce fichier a déjà été importé" + (deja.createdBy() == null ? "" : " par " + deja.createdBy())
                    + " : annulez d'abord l'import précédent pour le réimporter.");
        }

        List<EcritureSage> apercu = ecritures.stream()
                .sorted(Comparator.comparing(EcritureSage::equilibree)).limit(APERCU_MAX).toList();
        return new Analyse(p.fichier().nom(), r.type(), r.entetes(), r.colonnes(), r.lignesLues(), r.lignesIgnorees(),
                ecritures.size(), nbLignes, desequilibrees, td, tc, min, max, journaux,
                new ArrayList<>(p.comptes().values()), apercu, avert, existantes, deja);
    }

    // ------------------------------------------------------------------ import

    @Transactional
    public ImportDto importer(MultipartFile file, Options options) {
        Options o = options == null ? Options.DEFAUT : options;
        if (o.type() == ImportSage.Type.BALANCE && o.dateBalance() == null) {
            throw ApiException.badRequest("Indiquez la date des à-nouveaux de la balance");
        }
        Preparation p = preparer(file, o);
        if (importRepo.findFirstByEmpreinte(p.fichier().empreinte()).isPresent()) {
            throw ApiException.conflict("Ce fichier a déjà été importé : annulez d'abord l'import précédent");
        }
        List<EcritureSage> ecritures = p.resultat().ecritures();
        long desequilibrees = ecritures.stream().filter(e -> !e.equilibree()).count();
        if (desequilibrees > 0 && !o.ignorerDesequilibrees()) {
            throw ApiException.badRequest(desequilibrees + " écriture(s) déséquilibrée(s) : corrigez le fichier "
                    + "ou choisissez d'importer seulement les écritures équilibrées");
        }
        List<EcritureSage> aImporter = ecritures.stream().filter(EcritureSage::equilibree).toList();
        if (aImporter.isEmpty()) {
            throw ApiException.badRequest("Aucune écriture équilibrée à importer");
        }

        // Comptes : correspondance choisie (ou proposée), création des comptes absents du plan.
        Set<String> connus = new HashSet<>();
        compteRepo.findAll().forEach(c -> connus.add(c.getNumero()));
        Map<String, String> cible = new HashMap<>();
        int crees = 0;
        for (CompteSage cs : p.comptes().values()) {
            String choix = o.comptes() == null ? null : o.comptes().get(cs.numero());
            String numero = choix == null || choix.isBlank() ? cs.suggestion() : choix.trim();
            if (!NUMERO_NANYA.matcher(numero).matches()) {
                throw ApiException.badRequest("Compte NANYA invalide pour le compte Sage " + cs.numero() + " : " + numero);
            }
            if (!connus.contains(numero)) {
                String lib = cs.libelle() == null || cs.libelle().isBlank() ? "Compte " + numero + " (repris de Sage)"
                        : cs.libelle();
                compteRepo.save(new CompteComptable(numero, lib.length() > 150 ? lib.substring(0, 150) : lib));
                connus.add(numero);
                crees++;
            }
            cible.put(cs.numero(), numero);
        }

        ImportSage imp = new ImportSage();
        imp.setNomFichier(p.fichier().nom());
        imp.setEmpreinte(p.fichier().empreinte());
        imp.setType(p.resultat().type());
        imp = importRepo.save(imp);

        int lignes = 0;
        BigDecimal total = BigDecimal.ZERO;
        LocalDate min = null;
        LocalDate max = null;
        for (EcritureSage e : aImporter) {
            JournalCode journal = o.journaux() != null && o.journaux().get(e.journal()) != null
                    ? o.journaux().get(e.journal()) : SageAnalyseur.journal(e.journal());
            List<LigneRequest> lr = e.lignes().stream()
                    .map(l -> new LigneRequest(cible.get(l.compte()), l.libelle(), l.debit(), l.credit())).toList();
            String piece = e.piece().isBlank() ? null : e.piece();
            compta.creerEcritureImportee(SOURCE, imp.getId(), e.date(), journal, piece, e.libelle(), lr, connus);
            lignes += lr.size();
            total = total.add(e.debit());
            min = min == null || e.date().isBefore(min) ? e.date() : min;
            max = max == null || e.date().isAfter(max) ? e.date() : max;
        }
        imp.setNombreEcritures(aImporter.size());
        imp.setNombreLignes(lignes);
        imp.setTotalDebit(total);
        imp.setDateDebut(min);
        imp.setDateFin(max);
        imp.setComptesCrees(crees);
        return ImportDto.from(importRepo.save(imp));
    }

    @Transactional(readOnly = true)
    public List<ImportDto> historique() {
        return importRepo.findAllByOrderByIdDesc().stream().map(ImportDto::from).toList();
    }

    /** Annule un import : supprime ses écritures (les comptes créés restent dans le plan comptable). */
    @Transactional
    public void annuler(Long id) {
        ImportSage imp = importRepo.findById(id).orElseThrow(() -> ApiException.notFound("Import"));
        compta.supprimerParSource(SOURCE, imp.getId());
        importRepo.delete(imp);
    }

    // ------------------------------------------------------------------ préparation commune

    private Preparation preparer(MultipartFile file, Options options) {
        Options o = options == null ? Options.DEFAUT : options;
        Fichier f = lireFichier(file);
        List<List<String>> lignes = SageLecteur.lire(f.data(), f.nom());
        SageAnalyseur.Resultat r = SageAnalyseur.analyser(lignes, o.type(), o.colonnes(), o.dateBalance(), f.nom());
        return new Preparation(f, r, comptes(r));
    }

    /** Comptes Sage du fichier, avec le compte NANYA proposé pour chacun. */
    private Map<String, CompteSage> comptes(SageAnalyseur.Resultat r) {
        Map<String, String> plan = new HashMap<>();
        compteRepo.findAll().forEach(c -> plan.put(c.getNumero(), c.getLibelle()));
        Map<String, int[]> nb = new LinkedHashMap<>();
        Map<String, BigDecimal[]> montants = new HashMap<>();
        for (EcritureSage e : r.ecritures()) {
            for (LigneSage l : e.lignes()) {
                nb.computeIfAbsent(l.compte(), k -> new int[1])[0]++;
                BigDecimal[] m = montants.computeIfAbsent(l.compte(), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
                m[0] = m[0].add(l.debit());
                m[1] = m[1].add(l.credit());
            }
        }
        Map<String, CompteSage> out = new LinkedHashMap<>();
        nb.keySet().stream().sorted().forEach(numero -> {
            String sugg = suggestion(numero, plan);
            String lib = r.libellesComptes().get(numero);
            BigDecimal[] m = montants.get(numero);
            out.put(numero, new CompteSage(numero, lib, nb.get(numero)[0], m[0], m[1], sugg,
                    plan.getOrDefault(sugg, lib), !plan.containsKey(sugg)));
        });
        return out;
    }

    /**
     * Compte NANYA correspondant à un compte Sage : le même numéro s'il existe, sinon sans les zéros de fin
     * (Sage complète les comptes à 6 ou 8 chiffres : 60530000 → 6053), sinon le compte parent le plus proche du
     * plan (40110000 → 401), sinon un nouveau compte au numéro raccourci.
     */
    static String suggestion(String sage, Map<String, String> plan) {
        if (plan.containsKey(sage)) {
            return sage;
        }
        String court = sage;
        while (court.length() > 2 && court.endsWith("0")) {
            court = court.substring(0, court.length() - 1);
        }
        if (plan.containsKey(court)) {
            return court;
        }
        for (int len = court.length() - 1; len >= 3; len--) {
            String parent = court.substring(0, len);
            if (plan.containsKey(parent)) {
                return parent;
            }
        }
        return court.length() > 10 ? court.substring(0, 10) : court;
    }

    private static Fichier lireFichier(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("Fichier vide");
        }
        try {
            byte[] data = file.getBytes();
            String nom = Objects.requireNonNullElse(file.getOriginalFilename(), "export-sage");
            nom = nom.substring(nom.replace('\\', '/').lastIndexOf('/') + 1);
            if (nom.length() > 200) {
                nom = nom.substring(nom.length() - 200);
            }
            return new Fichier(nom, data, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)));
        } catch (IOException | NoSuchAlgorithmException e) {
            throw ApiException.badRequest("Lecture du fichier impossible");
        }
    }
}
