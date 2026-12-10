package pl.greencharge.charger.business;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.greencharge.charger.dto.ChargerResponse;
import pl.greencharge.charger.persistence.ChargerRepository;

import java.util.List;

@Service
public class ChargerService {

    private final ChargerRepository chargerRepository;

    public ChargerService(ChargerRepository chargerRepository) {
        this.chargerRepository = chargerRepository;
    }

    @Transactional(readOnly = true)
    public List<ChargerResponse> getChargers() {
        return chargerRepository.findAll(Sort.by("id")).stream()
                .map(charger -> new ChargerResponse(charger.getId(), charger.getName()))
                .toList();
    }
}
