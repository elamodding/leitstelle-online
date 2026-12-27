package de.leitstellelive.buildings;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.content.Catalog.Bay;
import java.util.List;
import org.junit.jupiter.api.Test;

class ParkingTest {

    @Test
    void generalSlotsTakeEveryVehicleButNoEquipment() {
        assertThat(Parking.fits(2, 0, List.of(), List.of("lf", "rw"), List.of())).isTrue();
        assertThat(Parking.fits(1, 0, List.of(), List.of("lf", "rw"), List.of())).isFalse();
        assertThat(Parking.fits(5, 0, List.of(), List.of(), List.of("anh"))).isFalse();
    }

    @Test
    void baysOnlyTakeTheirTypes() {
        List<Bay> bays = List.of(new Bay(2, List.of("wlf")));
        assertThat(Parking.fits(1, 0, bays, List.of("wlf", "wlf", "lf"), List.of())).isTrue();
        assertThat(Parking.fits(1, 0, bays, List.of("wlf", "wlf", "wlf"), List.of())).isTrue();
        assertThat(Parking.fits(1, 0, bays, List.of("lf", "lf"), List.of())).isFalse();
    }

    @Test
    void othersMoveSoThatEveryoneFindsAPlace() {
        // Das erste Fahrzeug nimmt den Platz für beide und muss für das zweite umziehen.
        List<Bay> bays = List.of(new Bay(1, List.of("a", "b")), new Bay(1, List.of("a")));
        assertThat(Parking.fits(0, 0, bays, List.of("a", "b"), List.of())).isTrue();
        assertThat(Parking.fits(0, 0, bays, List.of("b", "a"), List.of())).isTrue();
        assertThat(Parking.fits(0, 0, bays, List.of("b", "b"), List.of())).isFalse();
    }

    @Test
    void equipmentPushesVehiclesToGeneralSlots() {
        List<Bay> bays = List.of(new Bay(1, List.of("gw", "anh")));
        assertThat(Parking.fits(0, 0, bays, List.of("gw"), List.of("anh"))).isFalse();
        assertThat(Parking.fits(1, 0, bays, List.of("gw"), List.of("anh"))).isTrue();
    }

    @Test
    void flexibleSlotsTakeEquipmentToo() {
        List<Bay> bays = List.of(new Bay(1, List.of("anh")));
        assertThat(Parking.fits(3, 2, bays, List.of("lf"), List.of("anh", "anh", "ab"))).isTrue();
        assertThat(Parking.fits(3, 2, bays, List.of("lf", "lf"), List.of("anh", "anh", "ab"))).isFalse();
        assertThat(Parking.fits(9, 2, bays, List.of(), List.of("anh", "ab", "ab", "ab"))).isFalse();
    }
}
