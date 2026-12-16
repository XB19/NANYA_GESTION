package com.nanya.gestion.compta.sage;

import com.nanya.gestion.common.ApiException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lit un export Sage (Excel .xlsx / .xls, ou texte .csv / .txt) sous forme de tableau de cellules texte.
 * Les dates Excel sont rendues au format ISO (AAAA-MM-JJ) et les nombres Excel sans séparateur de milliers.
 */
final class SageLecteur {

    static final int LIGNES_MAX = 200_000;

    private SageLecteur() {
    }

    static List<List<String>> lire(byte[] data, String nomFichier) {
        if (data == null || data.length == 0) {
            throw ApiException.badRequest("Fichier vide");
        }
        String nom = nomFichier == null ? "" : nomFichier.toLowerCase(Locale.ROOT);
        boolean excel = nom.endsWith(".xlsx") || nom.endsWith(".xlsm") || nom.endsWith(".xls") || estExcel(data);
        if (nom.endsWith(".pdf")) {
            throw ApiException.badRequest("Les rapports PDF ne peuvent pas être lus de façon fiable : "
                    + "dans Sage, exportez le rapport au format Excel ou texte (CSV) puis importez ce fichier.");
        }
        List<List<String>> lignes = excel ? lireExcel(data) : lireTexte(data);
        if (lignes.isEmpty()) {
            throw ApiException.badRequest("Aucune donnée trouvée dans le fichier");
        }
        return lignes;
    }

    /** Signatures ZIP (xlsx) et OLE2 (xls). */
    private static boolean estExcel(byte[] d) {
        return d.length > 4 && ((d[0] == 'P' && d[1] == 'K')
                || ((d[0] & 0xFF) == 0xD0 && (d[1] & 0xFF) == 0xCF && (d[2] & 0xFF) == 0x11 && (d[3] & 0xFF) == 0xE0));
    }

    // ------------------------------------------------------------------ Excel

    private static List<List<String>> lireExcel(byte[] data) {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(data))) {
            // La feuille la plus remplie : les exports Sage n'en ont en général qu'une.
            Sheet feuille = null;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet s = wb.getSheetAt(i);
                if (feuille == null || s.getPhysicalNumberOfRows() > feuille.getPhysicalNumberOfRows()) {
                    feuille = s;
                }
            }
            List<List<String>> out = new ArrayList<>();
            if (feuille == null) {
                return out;
            }
            for (Row row : feuille) {
                if (out.size() >= LIGNES_MAX) {
                    throw ApiException.badRequest("Fichier trop long (" + LIGNES_MAX + " lignes au maximum)");
                }
                List<String> cells = new ArrayList<>();
                short last = row.getLastCellNum();
                for (int c = 0; c < Math.max(last, 0); c++) {
                    cells.add(texte(row.getCell(c)));
                }
                out.add(cells);
            }
            return out;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw ApiException.badRequest("Fichier Excel illisible : " + e.getMessage());
        }
    }

    private static String texte(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        switch (type) {
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return cell.getLocalDateTimeCellValue().toLocalDate().toString();
                }
                return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
            case STRING:
                return cell.getStringCellValue().trim();
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            default:
                return "";
        }
    }

    // ------------------------------------------------------------------ texte

    private static List<List<String>> lireTexte(byte[] data) {
        String contenu = decoder(data);
        if (!contenu.isEmpty() && contenu.charAt(0) == '﻿') {
            contenu = contenu.substring(1);
        }
        String[] brutes = contenu.split("\\r\\n|\\n|\\r", -1);
        char sep = separateur(brutes);
        List<List<String>> out = new ArrayList<>();
        for (String l : brutes) {
            if (out.size() >= LIGNES_MAX) {
                throw ApiException.badRequest("Fichier trop long (" + LIGNES_MAX + " lignes au maximum)");
            }
            out.add(decouper(l, sep));
        }
        while (!out.isEmpty() && out.get(out.size() - 1).stream().allMatch(String::isBlank)) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    /** UTF-8 si le fichier en est, sinon Windows-1252 (encodage habituel des exports Sage). */
    private static String decoder(byte[] data) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            return new String(data, Charset.forName("windows-1252"));
        }
    }

    /** Point-virgule ou tabulation en priorité : la virgule sert de séparateur décimal en français. */
    private static char separateur(String[] lignes) {
        int pv = 0;
        int tab = 0;
        int pipe = 0;
        for (int i = 0; i < Math.min(lignes.length, 50); i++) {
            pv += compter(lignes[i], ';');
            tab += compter(lignes[i], '\t');
            pipe += compter(lignes[i], '|');
        }
        if (tab > 0 && tab >= pv) {
            return '\t';
        }
        if (pv > 0) {
            return ';';
        }
        return pipe > 0 ? '|' : ',';
    }

    private static int compter(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) {
                n++;
            }
        }
        return n;
    }

    /** Découpe une ligne CSV, guillemets doubles compris ("" = guillemet littéral). */
    static List<String> decouper(String ligne, char sep) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean guillemets = false;
        for (int i = 0; i < ligne.length(); i++) {
            char ch = ligne.charAt(i);
            if (guillemets) {
                if (ch == '"') {
                    if (i + 1 < ligne.length() && ligne.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        guillemets = false;
                    }
                } else {
                    cur.append(ch);
                }
            } else if (ch == '"') {
                guillemets = true;
            } else if (ch == sep) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        out.add(cur.toString().trim());
        return out;
    }
}
