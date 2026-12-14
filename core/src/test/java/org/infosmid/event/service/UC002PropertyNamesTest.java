package org.infosmid.event.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.infosmid.event.usecase.UseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** UC-002 BR-018: the conversion of a request parameter name to a property name. */
class UC002PropertyNamesTest {

    @ParameterizedTest
    @CsvSource({
            "order-number, orderNumber",
            "ship-to-city, shipToCity",
            "region, region",
            "aB, aB",
            "a-b, aB",
            "event-id, eventId",
            "event-version, eventVersion",
            "published-at, publishedAt",
            "ingested-at, ingestedAt",
            "order_number, order_number",
            "a-B, aB",
            "x-1, x1"
    })
    @UseCase(id = "UC-002", businessRules = { "BR-018" })
    void removes_each_hyphen_and_writes_the_next_letter_in_upper_case(String name,
            String expected) {
        assertThat(PropertyNames.lowerCamelCase(name)).isEqualTo(expected);
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-018" })
    void keeps_the_case_of_the_first_letter() {
        assertThat(PropertyNames.lowerCamelCase("Order-number")).isEqualTo("OrderNumber");
    }

    @Test
    @UseCase(id = "UC-002", scenario = "A12: Field Is Not Valid", businessRules = { "BR-018" })
    void gives_an_empty_name_for_a_name_of_hyphens_only() {
        assertThat(PropertyNames.lowerCamelCase("-")).isEmpty();
        assertThat(PropertyNames.lowerCamelCase("---")).isEmpty();
        assertThat(PropertyNames.lowerCamelCase("")).isEmpty();
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-018" })
    void gives_the_same_name_for_two_spellings_so_they_merge() {
        assertThat(PropertyNames.lowerCamelCase("a-b"))
                .isEqualTo(PropertyNames.lowerCamelCase("aB"));
    }

    @Test
    @UseCase(id = "UC-002", businessRules = { "BR-018" })
    void gives_a_trailing_hyphen_no_letter() {
        assertThat(PropertyNames.lowerCamelCase("a-")).isEqualTo("a");
    }
}
