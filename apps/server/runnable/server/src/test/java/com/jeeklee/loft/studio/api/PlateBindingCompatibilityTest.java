package com.jeeklee.loft.studio.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.studio.api.api.DoorApi;
import com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlateBindingCompatibilityTest {
    record LegacyPlate(DoorPlateColor color) {}

    @ParameterizedTest
    @ValueSource(strings = {"\"VIOLET\"", "\" SKY \"", "\"0\"", "0", "-0", "1", "2", "3", "4", "5", "6", "7"})
    void rawStringParsingRetainsTheFormerJacksonEnumCoercions(String value) throws Exception {
        var mapper = new ObjectMapper();
        String body = "{\"color\":" + value + "}";
        var former = mapper.readValue(body, LegacyPlate.class).color();
        var raw = mapper.readValue(body, DoorApi.PlateRequest.class).color();
        assertThat(DoorPlateColor.of(java.util.Objects.requireNonNull(raw))).isEqualTo(former);
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN", "violet", "", "99", "-1", "-0", "01"})
    void unknownNamesAndOrdinalsStayInvalid(String value) {
        assertThatThrownBy(() -> new ObjectMapper().readValue("{\"color\":\"" + value + "\"}", LegacyPlate.class))
                .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
        assertThatThrownBy(() -> DoorPlateColor.of(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"8", "-1", "2147483648"})
    void integerTokensOutsideTheEnumStayInvalid(String value) throws Exception {
        var mapper = new ObjectMapper();
        String body = "{\"color\":" + value + "}";
        assertThatThrownBy(() -> mapper.readValue(body, LegacyPlate.class))
                .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
        var raw = mapper.readValue(body, DoorApi.PlateRequest.class).color();
        assertThatThrownBy(() -> DoorPlateColor.of(java.util.Objects.requireNonNull(raw)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
