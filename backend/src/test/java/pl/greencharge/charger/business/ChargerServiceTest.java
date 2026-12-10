package pl.greencharge.charger.business;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import pl.greencharge.charger.dto.ChargerResponse;
import pl.greencharge.charger.persistence.Charger;
import pl.greencharge.charger.persistence.ChargerRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChargerServiceTest {

    private final ChargerRepository chargerRepository = mock(ChargerRepository.class);
    private final ChargerService chargerService = new ChargerService(chargerRepository);

    @Test
    void requestsChargersSortedByIdAscending() {
        when(chargerRepository.findAll(Sort.by("id"))).thenReturn(List.of());

        chargerService.getChargers();

        verify(chargerRepository).findAll(Sort.by(Sort.Direction.ASC, "id"));
    }

    @Test
    void mapsChargersToDtosInRepositoryOrder() {
        Charger second = charger(2L, "North");
        Charger first = charger(1L, "South");
        when(chargerRepository.findAll(Sort.by("id"))).thenReturn(List.of(second, first));

        assertThat(chargerService.getChargers()).containsExactly(
                new ChargerResponse(2L, "North"),
                new ChargerResponse(1L, "South"));
    }

    @Test
    void returnsEmptyListWhenRepositoryHasNoChargers() {
        when(chargerRepository.findAll(Sort.by("id"))).thenReturn(List.of());

        assertThat(chargerService.getChargers()).isEmpty();
    }

    private static Charger charger(Long id, String name) {
        Charger charger = mock(Charger.class);
        when(charger.getId()).thenReturn(id);
        when(charger.getName()).thenReturn(name);
        return charger;
    }
}
