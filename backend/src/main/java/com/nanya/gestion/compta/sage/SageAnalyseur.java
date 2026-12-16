package com.nanya.gestion.compta.sage;

import com.nanya.gestion.compta.JournalCode;
import com.nanya.gestion.compta.sage.SageDtos.Colonnes;
import com.nanya.gestion.compta.sage.SageDtos.EcritureSage;
import com.nanya.gestion.compta.sage.SageDtos.LigneSage;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Interprète le tableau lu dans un export Sage : repère la ligne d'en-tête et le rôle de chaque colonne,
 * lit les montants et dates au format français, puis regroupe les lignes en écritures
 * (par journal + n° de pièce + date) ou, pour une balance, en une écriture d'à-nouveaux.
 * <p>
 * Formats pris en charge : journal des écritures, grand livre (avec ou sans colonne compte : le compte est
 * alors repris de la ligne de titre « 401000 Fournisseurs » qui précède ses mouvements), balance générale.
 */
final class SageAnalyseur {

    static final String JOURNAL_AN = "AN";

    private static final Pattern COMPTE = Pattern.compile("^[1-9][0-9]{1,12}$");
    private static final Pattern TITRE_COMPTE = Pattern.compile("^([1-9][0-9]{2,12})\\b\\s*[-:]?\\s*(.*)$");
    private static final DateTimeFormatter[] FORMATS_DATE = {
            fmt("dd/MM/uuuu"), fmt("d/M/uuuu"), fmt("dd/MM/uu"), fmt("dd-MM-uuuu"), fmt("dd.MM.uuuu"),
            fmt("ddMMuuuu"), fmt("ddMMuu"), fmt("uuuu-MM-dd"), fmt("uuuu/MM/dd"),
    };

    /** Résultat complet (toutes les écritures) avant mise en forme pour l'interface. */
    record Resultat(ImportSage.Type type, List<String> entetes, Colonnes colonnes, int lignesLues, int lignesIgnorees,
                    List<EcritureSage> ecritures, Map<String, String> libellesComptes, List<String> avertissements) {
    }

    private SageAnalyseur() {
    }

    private static DateTimeFormatter fmt(String p) {
        return DateTimeFormatter.ofPattern(p, Locale.FRANCE).withResolverStyle(ResolverStyle.STRICT);
    }

    static Resultat analyser(List<List<String>> lignes, ImportSage.Type typeForce, Colonnes colonnesForcees,
                             LocalDate dateBalance, String nomFichier) {
        int iEntete = trouverEntete(lignes);
        int largeur = lignes.stream().mapToInt(List::size).max().orElse(0);
        List<String> entetes = new ArrayList<>();
        for (int c = 0; c < largeur; c++) {
            String h = iEntete >= 0 ? cellule(lignes.get(iEntete), c) : "";
            if (h.isBlank() && iEntete > 0) {
                h = cellule(lignes.get(iEntete - 1), c);
            }
            entetes.add(h.isBlank() ? "Colonne " + (c + 1) : h);
        }
        Colonnes col = colonnesForcees != null ? colonnesForcees
                : iEntete >= 0 ? detecter(lignes, iEntete, typeForce) : Colonnes.VIDE;
        ImportSage.Type type = typeForce != null ? typeForce
                : col.date() != null ? ImportSage.Type.ECRITURES : ImportSage.Type.BALANCE;
        List<List<String>> donnees = lignes.subList(iEntete + 1, lignes.size());
        List<String> avert = new ArrayList<>();
        if (iEntete < 0) {
            avert.add("Ligne d'en-tête (Date, Compte, Débit, Crédit...) introuvable : indiquez le rôle des colonnes.");
        }
        if (col.compte() == null && type == ImportSage.Type.BALANCE) {
            avert.add("Colonne des numéros de compte introuvable : indiquez-la ci-dessous.");
        }
        if (col.debit() == null && col.credit() == null && col.montant() == null) {
            avert.add("Colonnes des montants (Débit / Crédit ou Montant) introuvables : indiquez-les ci-dessous.");
        }
        return type == ImportSage.Type.ECRITURES
                ? ecritures(donnees, iEntete + 1, col, entetes, avert)
                : balance(donnees, iEntete + 1, col, entetes, avert, dateBalance, nomFichier);
    }

    // ------------------------------------------------------------------ en-tête

    private enum Role { DATE, JOURNAL, PIECE, COMPTE, TIERS, LIBELLE, DEBIT, CREDIT, MONTANT, SENS }

    private static int trouverEntete(List<List<String>> lignes) {
        for (int i = 0; i < Math.min(lignes.size(), 40); i++) {
            boolean compte = false;
            boolean montant = false;
            int roles = 0;
            for (String cell : lignes.get(i)) {
                Role r = role(normaliser(cell));
                if (r == null) {
                    continue;
                }
                roles++;
                compte |= r == Role.COMPTE;
                montant |= r == Role.DEBIT || r == Role.CREDIT || r == Role.MONTANT;
            }
            if (compte && montant || roles >= 3 && montant) {
                return i;
            }
        }
        return -1;
    }

    private static Colonnes detecter(List<List<String>> lignes, int iEntete, ImportSage.Type type) {
        Map<Role, List<Integer>> pos = new LinkedHashMap<>();
        List<String> entete = lignes.get(iEntete);
        for (int c = 0; c < entete.size(); c++) {
            Role r = role(normaliser(entete.get(c)));
            if (r != null) {
                pos.computeIfAbsent(r, k -> new ArrayList<>()).add(c);
            }
        }
        // En-tête sur deux lignes (« N° compte | Intitulé | Mouvements | Soldes » puis « Débit | Crédit ») :
        // les rôles absents de la ligne principale sont cherchés sur la ligne du dessus.
        if (iEntete > 0) {
            List<String> dessus = lignes.get(iEntete - 1);
            Map<Role, List<Integer>> complement = new LinkedHashMap<>();
            for (int c = 0; c < dessus.size(); c++) {
                Role r = role(normaliser(dessus.get(c)));
                if (r != null && !pos.containsKey(r) && r != Role.DEBIT && r != Role.CREDIT) {
                    complement.computeIfAbsent(r, k -> new ArrayList<>()).add(c);
                }
            }
            pos.putAll(complement);
        }
        // Balance « Mouvements | Soldes » : les dernières colonnes Débit / Crédit sont les soldes.
        boolean dernier = type == ImportSage.Type.BALANCE || type == null && !pos.containsKey(Role.DATE);
        return new Colonnes(premier(pos, Role.DATE), premier(pos, Role.JOURNAL), premier(pos, Role.PIECE),
                premier(pos, Role.COMPTE), premier(pos, Role.TIERS), premier(pos, Role.LIBELLE),
                dernier ? dernier(pos, Role.DEBIT) : premier(pos, Role.DEBIT),
                dernier ? dernier(pos, Role.CREDIT) : premier(pos, Role.CREDIT),
                premier(pos, Role.MONTANT), premier(pos, Role.SENS));
    }

    private static Integer premier(Map<Role, List<Integer>> pos, Role r) {
        List<Integer> l = pos.get(r);
        return l == null ? null : l.get(0);
    }

    private static Integer dernier(Map<Role, List<Integer>> pos, Role r) {
        List<Integer> l = pos.get(r);
        return l == null ? null : l.get(l.size() - 1);
    }

    private static Role role(String h) {
        if (h.isEmpty() || h.length() > 40) {
            return null;
        }
        if (h.equals("sens") || h.equals("dc") || h.equals("debitcredit")) {
            return Role.SENS;
        }
        if (h.startsWith("journal") || h.startsWith("codejournal") || h.equals("jnl") || h.equals("codejnl")
                || h.equals("jl") || h.equals("cjnl")) {
            return Role.JOURNAL;
        }
        if (h.startsWith("date") && !h.contains("echeance")) {
            return Role.DATE;
        }
        if (h.contains("tiers") || h.contains("auxiliaire")) {
            return Role.TIERS;
        }
        if (h.contains("libelle") || h.contains("intitule") || h.contains("designation")) {
            return Role.LIBELLE;
        }
        if (h.contains("piece") || h.equals("ref") || h.equals("reference") || h.equals("nfacture")
                || h.equals("ndocument") || h.equals("document")) {
            return Role.PIECE;
        }
        if (h.contains("debit")) {
            return Role.DEBIT;
        }
        if (h.contains("credit")) {
            return Role.CREDIT;
        }
        if (h.contains("montant")) {
            return Role.MONTANT;
        }
        if (h.contains("compte") || h.contains("cpte") || h.equals("general") || h.equals("numero")
                || h.equals("ncpt") || h.equals("cpt")) {
            return Role.COMPTE;
        }
        return null;
    }

    static String normaliser(String s) {
        if (s == null) {
            return "";
        }
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    // ------------------------------------------------------------------ écritures

    private static Resultat ecritures(List<List<String>> donnees, int decalage, Colonnes col, List<String> entetes,
                                      List<String> avert) {
        Map<String, Acc> groupes = new LinkedHashMap<>();
        Map<String, String> libelles = new LinkedHashMap<>();
        int ignorees = 0;
        int sansCompte = 0;
        String ctxCompte = null;
        for (int i = 0; i < donnees.size(); i++) {
            List<String> l = donnees.get(i);
            LocalDate date = col.date() == null ? null : date(cellule(l, col.date()));
            if (date == null) {
                // Ligne de titre d'un grand livre : « 401000  Fournisseurs »
                String premiere = l.stream().filter(s -> !s.isBlank()).findFirst().orElse("");
                Matcher m = TITRE_COMPTE.matcher(premiere.replace(' ', ' ').trim());
                if (m.matches()) {
                    ctxCompte = m.group(1);
                    String lib = m.group(2).isBlank() ? texteApres(l, l.indexOf(premiere)) : m.group(2).trim();
                    if (!lib.isBlank()) {
                        libelles.putIfAbsent(ctxCompte, lib);
                    }
                }
                if (!l.stream().allMatch(String::isBlank)) {
                    ignorees++;
                }
                continue;
            }
            String compte = col.compte() == null ? null : compte(cellule(l, col.compte()));
            if (compte == null) {
                compte = ctxCompte;
            }
            BigDecimal[] dc = montants(l, col);
            if (dc == null || dc[0].signum() == 0 && dc[1].signum() == 0) {
                ignorees++;
                continue;
            }
            if (compte == null) {
                sansCompte++;
                ignorees++;
                continue;
            }
            String journal = col.journal() == null ? "" : cellule(l, col.journal()).trim().toUpperCase(Locale.ROOT);
            String piece = col.piece() == null ? "" : cellule(l, col.piece()).trim();
            String libelle = col.libelle() == null ? "" : cellule(l, col.libelle()).trim();
            String tiers = col.tiers() == null ? "" : cellule(l, col.tiers()).trim();
            if (!tiers.isBlank()) {
                libelle = libelle.isBlank() ? tiers : libelle + " - " + tiers;
            }
            String cle = journal + "|" + piece + "|" + date;
            int ligneFichier = decalage + i + 1;
            groupes.computeIfAbsent(cle, k -> new Acc(ligneFichier, date, journal, piece))
                    .lignes.add(new LigneSage(compte, libelle, dc[0], dc[1]));
        }
        if (sansCompte > 0) {
            avert.add(sansCompte + " ligne(s) avec un montant mais sans numéro de compte ont été ignorées.");
        }
        List<EcritureSage> ecritures = groupes.values().stream().map(Acc::toEcriture).toList();
        return new Resultat(ImportSage.Type.ECRITURES, entetes, col, donnees.size(), ignorees, ecritures, libelles, avert);
    }

    private static String texteApres(List<String> l, int i) {
        for (int k = i + 1; k < l.size(); k++) {
            if (!l.get(k).isBlank()) {
                return l.get(k).trim();
            }
        }
        return "";
    }

    private static final class Acc {
        final int ligne;
        final LocalDate date;
        final String journal;
        final String piece;
        final List<LigneSage> lignes = new ArrayList<>();

        Acc(int ligne, LocalDate date, String journal, String piece) {
            this.ligne = ligne;
            this.date = date;
            this.journal = journal;
            this.piece = piece;
        }

        EcritureSage toEcriture() {
            BigDecimal d = lignes.stream().map(LigneSage::debit).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal c = lignes.stream().map(LigneSage::credit).reduce(BigDecimal.ZERO, BigDecimal::add);
            String lib = lignes.stream().map(LigneSage::libelle).filter(s -> !s.isBlank()).findFirst()
                    .orElse(piece.isBlank() ? "Import Sage " + (journal.isBlank() ? "" : journal + " ") + "du " + date
                            : "Pièce " + piece);
            return new EcritureSage(ligne, date, journal, piece, lib, d, c, d.compareTo(c) == 0, List.copyOf(lignes));
        }
    }

    // ------------------------------------------------------------------ balance

    private static Resultat balance(List<List<String>> donnees, int decalage, Colonnes col, List<String> entetes,
                                    List<String> avert, LocalDate dateBalance, String nomFichier) {
        Map<String, BigDecimal> soldes = new LinkedHashMap<>();
        Map<String, String> libelles = new LinkedHashMap<>();
        int ignorees = 0;
        int premiere = -1;
        for (int i = 0; i < donnees.size(); i++) {
            List<String> l = donnees.get(i);
            String compte = col.compte() == null ? null : compte(cellule(l, col.compte()));
            BigDecimal[] dc = compte == null ? null : montants(l, col);
            if (compte == null || dc == null) {
                if (!l.stream().allMatch(String::isBlank)) {
                    ignorees++;
                }
                continue;
            }
            if (premiere < 0) {
                premiere = decalage + i + 1;
            }
            soldes.merge(compte, dc[0].subtract(dc[1]), BigDecimal::add);
            String lib = col.libelle() == null ? "" : cellule(l, col.libelle()).trim();
            if (!lib.isBlank()) {
                libelles.putIfAbsent(compte, lib);
            }
        }
        // Lignes de sous-total (« 40 », « 401 » au-dessus de « 401000 ») : à écarter pour ne pas compter deux fois.
        List<String> totaux = soldes.keySet().stream()
                .filter(c -> soldes.keySet().stream().anyMatch(o -> o.length() > c.length() && o.startsWith(c)))
                .toList();
        if (!totaux.isEmpty()) {
            totaux.forEach(soldes::remove);
            ignorees += totaux.size();
            avert.add(totaux.size() + " ligne(s) de sous-total écartée(s) (comptes " + String.join(", ",
                    totaux.subList(0, Math.min(totaux.size(), 8))) + (totaux.size() > 8 ? "..." : "") + ").");
        }
        List<LigneSage> lignes = new ArrayList<>();
        soldes.forEach((c, s) -> {
            if (s.signum() != 0) {
                lignes.add(new LigneSage(c, "Reprise balance Sage", s.signum() > 0 ? s : BigDecimal.ZERO,
                        s.signum() < 0 ? s.negate() : BigDecimal.ZERO));
            }
        });
        List<EcritureSage> ecritures = new ArrayList<>();
        if (!lignes.isEmpty()) {
            BigDecimal d = lignes.stream().map(LigneSage::debit).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal c = lignes.stream().map(LigneSage::credit).reduce(BigDecimal.ZERO, BigDecimal::add);
            LocalDate date = dateBalance != null ? dateBalance : LocalDate.now().withDayOfYear(1);
            ecritures.add(new EcritureSage(premiere, date, JOURNAL_AN, "AN-SAGE",
                    "Reprise de la balance Sage (" + nomFichier + ")", d, c, d.compareTo(c) == 0, lignes));
        }
        return new Resultat(ImportSage.Type.BALANCE, entetes, col, donnees.size(), ignorees, ecritures, libelles, avert);
    }

    // ------------------------------------------------------------------ valeurs

    private static String cellule(List<String> l, Integer c) {
        return c == null || c < 0 || c >= l.size() || l.get(c) == null ? "" : l.get(c);
    }

    /** Numéro de compte général : chiffres uniquement (les comptes tiers alphanumériques sont refusés). */
    static String compte(String s) {
        String t = s.replace(" ", "").replace(" ", "").trim();
        return COMPTE.matcher(t).matches() ? t : null;
    }

    /** [débit, crédit] positifs ; null si un montant est illisible. */
    private static BigDecimal[] montants(List<String> l, Colonnes col) {
        BigDecimal d = BigDecimal.ZERO;
        BigDecimal c = BigDecimal.ZERO;
        if (col.debit() != null || col.credit() != null) {
            d = col.debit() == null ? BigDecimal.ZERO : montant(cellule(l, col.debit()));
            c = col.credit() == null ? BigDecimal.ZERO : montant(cellule(l, col.credit()));
        } else if (col.montant() != null) {
            BigDecimal m = montant(cellule(l, col.montant()));
            if (m == null) {
                return null;
            }
            // Sens D / C ; sans colonne sens, un montant négatif est un crédit (traité plus bas).
            String sens = col.sens() == null ? "" : normaliser(cellule(l, col.sens()));
            if (sens.startsWith("c")) {
                c = m;
            } else {
                d = m;
            }
        }
        if (d == null || c == null) {
            return null;
        }
        // Montants négatifs : passés de l'autre côté. Débit et crédit sur la même ligne : solde net.
        if (d.signum() < 0) {
            c = c.add(d.negate());
            d = BigDecimal.ZERO;
        }
        if (c.signum() < 0) {
            d = d.add(c.negate());
            c = BigDecimal.ZERO;
        }
        if (d.signum() > 0 && c.signum() > 0) {
            BigDecimal net = d.subtract(c);
            d = net.signum() > 0 ? net : BigDecimal.ZERO;
            c = net.signum() < 0 ? net.negate() : BigDecimal.ZERO;
        }
        return new BigDecimal[]{d.setScale(2, RoundingMode.HALF_UP), c.setScale(2, RoundingMode.HALF_UP)};
    }

    /** « 1 234 567,50 », « 1.234,50 », « 1234.5 », « -12 000 », « (12 000) », « 12 000 F » ; vide = 0, illisible = null. */
    static BigDecimal montant(String brut) {
        String s = brut == null ? "" : brut.replaceAll("[\\s  ]", "").replaceAll("(?i)(fcfa|cfa|xof|f|€)$", "");
        if (s.isEmpty() || s.equals("-")) {
            return BigDecimal.ZERO;
        }
        boolean negatif = false;
        if (s.startsWith("(") && s.endsWith(")")) {
            negatif = true;
            s = s.substring(1, s.length() - 1);
        }
        if (s.endsWith("-")) {
            negatif = true;
            s = s.substring(0, s.length() - 1);
        }
        if (s.startsWith("-")) {
            negatif = !negatif;
            s = s.substring(1);
        } else if (s.startsWith("+")) {
            s = s.substring(1);
        }
        int virgule = s.lastIndexOf(',');
        int point = s.lastIndexOf('.');
        if (virgule >= 0 && point >= 0) {
            s = virgule > point ? s.replace(".", "").replace(',', '.') : s.replace(",", "");
        } else if (virgule >= 0) {
            s = s.indexOf(',') == virgule ? s.replace(',', '.') : s.replace(",", "");
        } else if (point >= 0 && s.matches("^\\d{1,3}(\\.\\d{3})+$")) {
            s = s.replace(".", "");
        }
        if (!s.matches("^\\d+(\\.\\d+)?$")) {
            return null;
        }
        BigDecimal v = new BigDecimal(s);
        return negatif ? v.negate() : v;
    }

    static LocalDate date(String brut) {
        String s = brut == null ? "" : brut.trim();
        if (s.length() > 10 && s.matches("^\\d{4}-\\d{2}-\\d{2}[T ].*")) {
            s = s.substring(0, 10);
        }
        if (s.length() > 10 && s.matches("^\\d{2}/\\d{2}/\\d{4} .*")) {
            s = s.substring(0, 10);
        }
        if (s.length() < 6 || s.length() > 10) {
            return null;
        }
        for (DateTimeFormatter f : FORMATS_DATE) {
            try {
                LocalDate d = LocalDate.parse(s, f);
                if (d.getYear() >= 1990 && d.getYear() <= 2100) {
                    return d;
                }
            } catch (DateTimeParseException ignored) {
                // format suivant
            }
        }
        return null;
    }

    /** Journal NANYA proposé pour un code journal Sage (ACH, VTE, BQ1, CAI, OD, AN, SAL...). */
    static JournalCode journal(String code) {
        String c = normaliser(code);
        if (c.startsWith("ach") || c.startsWith("ha") || c.startsWith("fournisseur")) {
            return JournalCode.ACHATS;
        }
        if (c.startsWith("v") || c.startsWith("client")) {
            return JournalCode.VENTES;
        }
        if (c.startsWith("ca") || c.startsWith("cs") || c.startsWith("esp")) {
            return JournalCode.CAISSE;
        }
        if (c.startsWith("bq") || c.startsWith("ba") || c.startsWith("bn") || c.startsWith("bk") || c.startsWith("bi")
                || c.startsWith("ch")) {
            return JournalCode.BANQUE;
        }
        if (c.startsWith("sa") || c.startsWith("pai") || c.startsWith("pa") || c.startsWith("rh")) {
            return JournalCode.PAIE;
        }
        return JournalCode.OD;
    }
}
