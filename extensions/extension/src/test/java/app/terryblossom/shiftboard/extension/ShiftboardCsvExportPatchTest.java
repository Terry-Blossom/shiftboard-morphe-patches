package app.terryblossom.shiftboard.extension;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ShiftboardCsvExportPatchTest {

    @Test
    public void csvText_prefixesFormulaTriggersAndEscapesRfc4180() {
        assertEquals("", ShiftboardCsvExportPatch.csvText(null));
        assertEquals("", ShiftboardCsvExportPatch.csvText(""));
        assertEquals("通常店舗", ShiftboardCsvExportPatch.csvText("通常店舗"));

        assertEquals("'=SUM(A1:A2)", ShiftboardCsvExportPatch.csvText("=SUM(A1:A2)"));
        assertEquals("'+81-90-1234", ShiftboardCsvExportPatch.csvText("+81-90-1234"));
        assertEquals("'-100", ShiftboardCsvExportPatch.csvText("-100"));
        assertEquals("'@cmd", ShiftboardCsvExportPatch.csvText("@cmd"));
        assertEquals("'\t123", ShiftboardCsvExportPatch.csvText("\t123"));
        assertEquals("\"'\r=1\"", ShiftboardCsvExportPatch.csvText("\r=1"));

        assertEquals("\"'=1,2\"", ShiftboardCsvExportPatch.csvText("=1,2"));
        assertEquals("\"'=1\"\"2\"", ShiftboardCsvExportPatch.csvText("=1\"2"));
        assertEquals("\"'=1\n2\"", ShiftboardCsvExportPatch.csvText("=1\n2"));
        assertEquals("\"a,b\nc\"\"d\"", ShiftboardCsvExportPatch.csvText("a,b\nc\"d"));
    }

    @Test
    public void csv_doesNotPrefixNumericOrDateValues() {
        assertEquals("", ShiftboardCsvExportPatch.csv(null));
        assertEquals("", ShiftboardCsvExportPatch.csv(""));
        assertEquals("-100", ShiftboardCsvExportPatch.csv("-100"));
        assertEquals("+100", ShiftboardCsvExportPatch.csv("+100"));
        assertEquals("2026-12-31", ShiftboardCsvExportPatch.csv("2026-12-31"));
        assertEquals("\"1,000\"", ShiftboardCsvExportPatch.csv("1,000"));
    }
}
