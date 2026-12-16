package com.nanya.gestion.compta.sage;

import com.nanya.gestion.compta.JournalCode;
import com.nanya.gestion.compta.sage.SageDtos.EcritureSage;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SageAnalyseurTest {

    static final String JOURNAL = """
            Journal des écritures - Sage 100;;;;;;;
            Période du 01/01/2025 au 31/01/2025;;;;;;;
            Code journal;Date;N° pièce;N° compte général;N° compte tiers;Libellé écriture;Débit;Crédit
            ACH;05/01/2025;FA001;60100000;;Achat ciment;1 500 000,00;
            ACH;05/01/2025;FA001;40100000;CIMTOGO;Achat ciment;;1 500 000,00
            BQ1;10/01/2025;VIR01;40100000;CIMTOGO;Règlement;1 500 000,00;
            BQ1;10/01/2025;VIR01;52110000;;Règlement;;1 500 000,00
            VTE;12/01/2025;FV01;41100000;;Vente;200 000;
            VTE;12/01/2025;FV01;70100000;;Vente;;150 000
            ;;;;;Total journal;3 200 000,00;3 150 000,00
            """;

    static final String BALANCE = """
            Balance générale au 31/12/2024;;;;;
            N° compte;Intitulé;Mouvements;;Soldes;
            ;;Débit;Crédit;Débit;Crédit
            40;Total comptes 40;;;;300 000
            40100000;Fournisseurs;100 000;400 000;;300 000
            52100000;Banque BIA;900 000;100 000;800 000;
            57100000;Caisse;;;50 000;
            10100000;Capital;;;;550 000
            ;Total balance;1 000 000;500 000;850 000;1 150 000
            """;

    static final String GRAND_LIVRE = """
            Grand livre;;;;;
            Date;Journal;Pièce;Libellé;Débit;Crédit
            401000 Fournisseurs;;;;;
            05/01/2025;ACH;FA1;Achat;;1000
            Total 401000;;;;;1000
            601000;Achats de marchandises;;;;
            05/01/2025;ACH;FA1;Achat;1000;
            """;

    private static SageAnalyseur.Resultat analyser(String contenu, Charset cs, ImportSage.Type type) {
        return SageAnalyseur.analyser(SageLecteur.lire(contenu.getBytes(cs), "export.csv"), type, null,
                LocalDate.of(2025, 1, 1), "export.csv");
    }

    @Test
    void journalDesEcrituresWindows1252() {
        var r = analyser(JOURNAL, Charset.forName("windows-1252"), null);
        assertThat(r.type()).isEqualTo(ImportSage.Type.ECRITURES);
        assertThat(r.ecritures()).hasSize(3);
        EcritureSage achat = r.ecritures().get(0);
        assertThat(achat.journal()).isEqualTo("ACH");
        assertThat(achat.piece()).isEqualTo("FA001");
        assertThat(achat.date()).isEqualTo(LocalDate.of(2025, 1, 5));
        assertThat(achat.equilibree()).isTrue();
        assertThat(achat.debit()).isEqualByComparingTo("1500000");
        assertThat(achat.lignes().get(1).libelle()).isEqualTo("Achat ciment - CIMTOGO");
        assertThat(r.ecritures().get(2).equilibree()).isFalse();
        assertThat(r.lignesIgnorees()).isEqualTo(1); // ligne « Total journal »
    }

    @Test
    void balanceSurDeuxLignesDEnTeteSansSousTotaux() {
        var r = analyser(BALANCE, StandardCharsets.UTF_8, null);
        assertThat(r.type()).isEqualTo(ImportSage.Type.BALANCE);
        assertThat(r.colonnes().compte()).isZero();
        assertThat(r.colonnes().debit()).isEqualTo(4);
        assertThat(r.ecritures()).hasSize(1);
        EcritureSage an = r.ecritures().get(0);
        assertThat(an.equilibree()).isTrue();
        assertThat(an.debit()).isEqualByComparingTo("850000");
        assertThat(an.lignes()).extracting(SageDtos.LigneSage::compte)
                .containsExactly("40100000", "52100000", "57100000", "10100000");
        assertThat(r.libellesComptes()).containsEntry("52100000", "Banque BIA");
    }

    @Test
    void grandLivreSansColonneCompte() {
        var r = analyser(GRAND_LIVRE, StandardCharsets.UTF_8, null);
        assertThat(r.ecritures()).hasSize(1);
        EcritureSage e = r.ecritures().get(0);
        assertThat(e.equilibree()).isTrue();
        assertThat(e.lignes()).extracting(SageDtos.LigneSage::compte).containsExactly("401000", "601000");
        assertThat(r.libellesComptes()).containsEntry("401000", "Fournisseurs").containsEntry("601000", "Achats de marchandises");
    }

    @Test
    void exportExcelAvecDatesEtComptesNumeriques() throws Exception {
        byte[] xlsx;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet s = wb.createSheet("Journal");
            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("dd/mm/yyyy"));
            s.createRow(0).createCell(0).setCellValue("Journal de banque");
            Row h = s.createRow(2);
            String[] titres = {"Date", "Journal", "N° pièce", "Compte", "Libellé", "Débit", "Crédit"};
            for (int i = 0; i < titres.length; i++) {
                h.createCell(i).setCellValue(titres[i]);
            }
            Object[][] lignes = {{"BQ", "R1", 41100000d, "Règlement client", null, 250000.5d},
                                 {"BQ", "R1", 52100000d, "Règlement client", 250000.5d, null}};
            for (int r = 0; r < lignes.length; r++) {
                Row row = s.createRow(3 + r);
                Cell d = row.createCell(0);
                d.setCellValue(LocalDate.of(2025, 3, 15));
                d.setCellStyle(dateStyle);
                row.createCell(1).setCellValue((String) lignes[r][0]);
                row.createCell(2).setCellValue((String) lignes[r][1]);
                row.createCell(3).setCellValue((Double) lignes[r][2]);
                row.createCell(4).setCellValue((String) lignes[r][3]);
                if (lignes[r][4] != null) row.createCell(5).setCellValue((Double) lignes[r][4]);
                if (lignes[r][5] != null) row.createCell(6).setCellValue((Double) lignes[r][5]);
            }
            wb.write(out);
            xlsx = out.toByteArray();
        }
        var r = SageAnalyseur.analyser(SageLecteur.lire(xlsx, "journal.xlsx"), null, null, null, "journal.xlsx");
        assertThat(r.ecritures()).hasSize(1);
        EcritureSage e = r.ecritures().get(0);
        assertThat(e.date()).isEqualTo(LocalDate.of(2025, 3, 15));
        assertThat(e.equilibree()).isTrue();
        assertThat(e.debit()).isEqualByComparingTo("250000.50");
        assertThat(e.lignes()).extracting(SageDtos.LigneSage::compte).containsExactly("41100000", "52100000");
    }

    @Test
    void montantsEtDatesAuFormatFrancais() {
        assertThat(SageAnalyseur.montant("1 234 567,50")).isEqualByComparingTo("1234567.50");
        assertThat(SageAnalyseur.montant("1 234,50")).isEqualByComparingTo("1234.50");
        assertThat(SageAnalyseur.montant("1.234,50")).isEqualByComparingTo("1234.50");
        assertThat(SageAnalyseur.montant("1,234.50")).isEqualByComparingTo("1234.50");
        assertThat(SageAnalyseur.montant("1234.5")).isEqualByComparingTo("1234.5");
        assertThat(SageAnalyseur.montant("(12 000)")).isEqualByComparingTo("-12000");
        assertThat(SageAnalyseur.montant("12 000 F")).isEqualByComparingTo("12000");
        assertThat(SageAnalyseur.montant("")).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(SageAnalyseur.montant("abc")).isNull();
        assertThat(SageAnalyseur.date("05/01/2025")).isEqualTo(LocalDate.of(2025, 1, 5));
        assertThat(SageAnalyseur.date("050125")).isEqualTo(LocalDate.of(2025, 1, 5));
        assertThat(SageAnalyseur.date("2025-01-05")).isEqualTo(LocalDate.of(2025, 1, 5));
        assertThat(SageAnalyseur.date("31/02/2025")).isNull();
    }

    @Test
    void correspondanceDesComptesEtJournaux() {
        Map<String, String> plan = Map.of("401", "Fournisseurs", "521", "Banque", "6053", "Carburants", "411", "Clients");
        assertThat(SageImportService.suggestion("40100000", plan)).isEqualTo("401");
        assertThat(SageImportService.suggestion("60530000", plan)).isEqualTo("6053");
        assertThat(SageImportService.suggestion("52110000", plan)).isEqualTo("521");
        assertThat(SageImportService.suggestion("401", plan)).isEqualTo("401");
        assertThat(SageImportService.suggestion("28410000", plan)).isEqualTo("2841");
        assertThat(SageAnalyseur.journal("ACH")).isEqualTo(JournalCode.ACHATS);
        assertThat(SageAnalyseur.journal("VTE")).isEqualTo(JournalCode.VENTES);
        assertThat(SageAnalyseur.journal("BQ1")).isEqualTo(JournalCode.BANQUE);
        assertThat(SageAnalyseur.journal("CAI")).isEqualTo(JournalCode.CAISSE);
        assertThat(SageAnalyseur.journal("SAL")).isEqualTo(JournalCode.PAIE);
        assertThat(SageAnalyseur.journal("OD")).isEqualTo(JournalCode.OD);
        assertThat(SageAnalyseur.journal("AN")).isEqualTo(JournalCode.OD);
    }
}
