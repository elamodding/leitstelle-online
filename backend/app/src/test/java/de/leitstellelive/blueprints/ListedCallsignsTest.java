package de.leitstellelive.blueprints;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ListedCallsignsTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Florian Dresden 02/83-02 - RTW (24 h) | Florian Dresden 02/83-02",
            "Florian Musterstadt 1/33-1 - DLA(K) 23/12 | Florian Musterstadt 1/33-1",
            "Florian Crottendorf 24/01 - TLF 20/40-SL | Florian Crottendorf 24/01",
            "Florian Dresden 03/83-21 (-22, -23) - RTW-MANV (Springerbesatzung von HLF 10) | Florian Dresden 03/83-21",
            "Florian Dresden 03/82-01 - NEF (Reserve, Rotation mit 82-02) | Florian Dresden 03/82-01",
            "Florian Frankfurt (Oder) 01/11-01: ELW 1 | Florian Frankfurt (Oder) 01/11-01",
            "Florian Baden-Baden 1/46-1 HLF 20 | Florian Baden-Baden 1/46-1",
            "Florian St. Augustin 3/44 LF 20 | Florian St. Augustin 3/44",
            "Florian SO 1/83-1 RTW (24 h) | Florian SO 1/83-1",
            "Florian 1/83-1 (RTW, Mo-Fr 7-19 Uhr) | Florian 1/83-1",
            "Florian Gangelt 1 HLF20 1 | Florian Gangelt 1 HLF20 1",
            "Florian Köln 05-DLK23-01 - Drehleiter | Florian Köln 05-DLK23-01",
            "Heros Musterstadt 22/51 - GKW I | Heros Musterstadt 22/51",
            "Rettung 1/85-1 - KTW (Mo-Fr 7-19 Uhr) | Rettung 1/85-1",
            "Rettung 1/83-5 - RTW 19:00-07:00 | Rettung 1/83-5",
            "Rettung 1/83-1 (RTW, bei Bedarf) | Rettung 1/83-1",
            "Christoph 38 - RTH | Christoph 38",
            "Einstein 12/31 - FuStW | Einstein 12/31",
            "HLF 20 - Florian Musterstadt 1/46-1 | Florian Musterstadt 1/46-1",
            "RTW (Akkon Musterstadt 1/83-1) | Akkon Musterstadt 1/83-1",
            "11/18-01 - MZF | 11/18-01",
            "1-83-1 RTW | 1-83-1",
            "1-HLF20-1 | 1-HLF20-1",
            "RTW 1/83-1 | 1/83-1",
            "Florian Musterstadt 1/83–1 RTW | Florian Musterstadt 1/83–1",
            "Florian Musterstadt 1–83–1 RTW | Florian Musterstadt 1–83–1",
            "1/83‑1 RTW | 1/83‑1",
            "Florian Bochum 01-GW-L2-01 | Florian Bochum 01-GW-L2-01",
            "Florian Bochum 1 LF20-KatS 1 | Florian Bochum 1 LF20-KatS 1",
            "Florian Bochum 1 TSF-W 1 - Iveco | Florian Bochum 1 TSF-W 1",
            "Florian Bochum 1-AB-Atemschutz-1 | Florian Bochum 1-AB-Atemschutz-1",
            "Florian Bochum 1 LF 20 1 | Florian Bochum 1 LF 20 1",
            "1-GW-L2-1 | 1-GW-L2-1",
            "Florian Dorf 44 LF 20 | Florian Dorf 44",
            "Florian Dorf 42 LF 10/6 | Florian Dorf 42",
            "Florian Dorf 11 ELW 1 | Florian Dorf 11",
            "Florian SW 1/46-1 HLF 20 | Florian SW 1/46-1",
            "Florian Musterstadt: 1/46-1 HLF 20 | Florian Musterstadt 1/46-1",
            "'Florian Musterstadt, 1/46-1 HLF 20' | Florian Musterstadt 1/46-1",
            "Florian Musterstadt - 1/46-1 HLF 20 | Florian Musterstadt 1/46-1",
            "florian musterstadt 1/46-1 HLF 20 | florian musterstadt 1/46-1",
            "Florian Wolfsburg 1/46-1 HLF 20 | Florian Wolfsburg 1/46-1",
            "RTW 10/83-1 | 10/83-1",
            "MTW 10/19-1 | 10/19-1",
            "Christoph Berlin - ITH | Christoph Berlin",
            "Christoph Westfalen | Christoph Westfalen"})
    void takesTheNameAsItStands(String row, String name) {
        assertThat(ListedCallsigns.of(row, 1)).containsExactly(name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"HLF 20/16", "DLK 23/12 - MAN", "Drehleiter 23/12", "Tanklöschfahrzeug 16/25", "TLF 20/40-SL", "LF 16/12-2", "LF 8/6", "AB-Mulde 1", "KTW 7-19 Uhr Mo-Fr", "7-19 Uhr KTW",
            "RTW 24/7", "24/7 RTW", "RTW (24 h)", "2x RTW", "NEF (Reserve für 1/82-1)", "NEF Reserve für 1/82-1", "Florian Musterdorf LF 20", "RTW 12-05-2026", "12/05/26 HLF 20", "Unimog 4x4", "Rettung 7-19 Uhr RTW",
            "Rettungswache 2", "NEA 50kVA", "LHF 16/12", "StLF 10/6", "HTLF 16/25", "GTLF 24/50", "VLF 8/6", "FLF 40/60-6", "TMF 23/12", "TroTLF 16/24", "Löschfahrzeuge 16/12", "Tanklöscher 16/25",
            "Magirus 170/11", "MAN 8/136", "Löschzug 1/2", "HLF 20 (ehem. 2/46-1)", "RTW - MB Sprinter - Ambulanz Mobile Tigis 2018", "Rettung Musterstadt Baujahr 2019", "Rettungsdienst Musterstadt 24/7",
            "Florian Berlin LHF 1100/1", "Christoph fährt mit"})
    void inventsNoName(String row) {
        assertThat(ListedCallsigns.of(row, 1)).isEmpty();
    }

    @Test
    void severalVehiclesCanHaveSeveralNames() {
        assertThat(ListedCallsigns.of("2x RTW: Florian Dresden 2/83-1, Florian Dresden 2/83-2", 2)).containsExactly("Florian Dresden 2/83-1", "Florian Dresden 2/83-2");
        assertThat(ListedCallsigns.of("3x RTW Florian Dresden 2/83-1, 2/83-2", 3)).containsExactly("Florian Dresden 2/83-1", "2/83-2");
        assertThat(ListedCallsigns.of("2x Florian Dresden 2/83-1 - RTW", 2)).containsExactly("Florian Dresden 2/83-1");
        assertThat(ListedCallsigns.of("x ".repeat(150) + "Florian " + "a ".repeat(140), 1)).isEmpty();
    }
}
