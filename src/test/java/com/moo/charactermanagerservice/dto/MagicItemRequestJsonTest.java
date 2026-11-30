package com.moo.charactermanagerservice.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The JSON of the magic-item fields: the three optional request fields on every body that
 * writes a custom item, the attunement endpoint's bodies, and the names the views send.
 * A body written before the fields existed still reads, with all three unset.
 */
class MagicItemRequestJsonTest {

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void addLootItem_carriesRarityAndAttunement_andReadsWithoutThem() throws Exception {
        AddLootItemRequest magic = mapper.readValue("{\"customName\":\"Cloak of Stars\",\"qty\":1,"
                + "\"category\":\"gear\",\"rarity\":\"very rare\",\"requiresAttunement\":true,"
                + "\"attunementNote\":\"by a wizard\"}", AddLootItemRequest.class);

        assertThat(magic.customName()).isEqualTo("Cloak of Stars");
        assertThat(magic.category()).isEqualTo("gear");
        assertThat(magic.rarity()).isEqualTo("very rare");
        assertThat(magic.requiresAttunement()).isTrue();
        assertThat(magic.attunementNote()).isEqualTo("by a wizard");

        AddLootItemRequest older = mapper.readValue(
                "{\"customName\":\"Goblin Ear\",\"qty\":4,\"valueGp\":0.5}", AddLootItemRequest.class);
        assertThat(older.valueGp()).isEqualTo(0.5);
        assertThat(older.rarity()).isNull();
        assertThat(older.requiresAttunement()).isNull();
        assertThat(older.attunementNote()).isNull();
    }

    @Test
    void addShopItem_carriesRarityAndAttunement_andReadsWithoutThem() throws Exception {
        AddShopItemRequest magic = mapper.readValue("{\"customName\":\"Sun Blade\",\"priceCp\":500000,"
                + "\"category\":\"weapon\",\"damage\":\"1d8 radiant\",\"rarity\":\"RARE\","
                + "\"requiresAttunement\":true,\"attunementNote\":\"by a paladin\"}", AddShopItemRequest.class);

        assertThat(magic.priceCp()).isEqualTo(500000L);
        assertThat(magic.damage()).isEqualTo("1d8 radiant");
        assertThat(magic.rarity()).isEqualTo("RARE");
        assertThat(magic.requiresAttunement()).isTrue();
        assertThat(magic.attunementNote()).isEqualTo("by a paladin");

        AddShopItemRequest catalog = mapper.readValue(
                "{\"catalogItemKey\":\"longsword\",\"priceCp\":1200}", AddShopItemRequest.class);
        assertThat(catalog.catalogItemKey()).isEqualTo("longsword");
        assertThat(catalog.rarity()).isNull();
        assertThat(catalog.requiresAttunement()).isNull();
    }

    @Test
    void theLootImport_andTheOpenLootContents_carryThemOnEachLine() throws Exception {
        String lines = "{\"coinGp\":12.5,\"items\":[{\"key\":\"longsword\",\"qty\":2},"
                + "{\"name\":\"Cloak of Stars\",\"rarity\":\"legendary\",\"requiresAttunement\":true,"
                + "\"attunementNote\":\"by a spellcaster\"}]}";

        ImportLootRequest imported = mapper.readValue(lines, ImportLootRequest.class);
        assertThat(imported.items().get(0).rarity()).isNull();
        assertThat(imported.items().get(0).requiresAttunement()).isNull();
        assertThat(imported.items().get(1).rarity()).isEqualTo("legendary");
        assertThat(imported.items().get(1).requiresAttunement()).isTrue();
        assertThat(imported.items().get(1).attunementNote()).isEqualTo("by a spellcaster");

        OpenLootRequest opened = mapper.readValue("{\"name\":\"Vault\",\"contents\":" + lines + "}",
                OpenLootRequest.class);
        assertThat(opened.contents().items().get(1).rarity()).isEqualTo("legendary");
        assertThat(opened.contents().items().get(1).requiresAttunement()).isTrue();
    }

    @Test
    void theShopImport_carriesThemOnEachLine() throws Exception {
        ImportShopRequest imported = mapper.readValue("{\"name\":\"Curios\",\"items\":["
                + "{\"key\":\"longsword\",\"priceGp\":12},"
                + "{\"name\":\"Sun Blade\",\"priceGp\":5000,\"category\":\"weapon\",\"rarity\":\"rare\","
                + "\"requiresAttunement\":true,\"attunementNote\":\"by a paladin\"}]}", ImportShopRequest.class);

        assertThat(imported.items().get(0).key()).isEqualTo("longsword");
        assertThat(imported.items().get(0).rarity()).isNull();
        assertThat(imported.items().get(1).priceGp()).isEqualTo(5000.0);
        assertThat(imported.items().get(1).rarity()).isEqualTo("rare");
        assertThat(imported.items().get(1).requiresAttunement()).isTrue();
        assertThat(imported.items().get(1).attunementNote()).isEqualTo("by a paladin");
    }

    @Test
    void theAttunementBodies() throws Exception {
        SetAttunementRequest on = mapper.readValue(
                "{\"attuned\":true,\"name\":\"Cloak of Stars\"}", SetAttunementRequest.class);
        assertThat(on.attuned()).isTrue();
        assertThat(on.name()).isEqualTo("Cloak of Stars");
        assertThat(mapper.readValue("{\"attuned\":false,\"name\":\"Ring\"}", SetAttunementRequest.class).attuned())
                .isFalse();
        assertThat(mapper.readValue("{}", SetAttunementRequest.class).attuned()).isNull();

        String result = mapper.writeValueAsString(new AttunementResult(
                List.of(Map.of("name", "Ring"))));
        assertThat(result).isEqualTo("{\"inventory\":[{\"name\":\"Ring\"}]}");
    }

    @Test
    void theViews_sendTheThreeFields_underTheirContractNames() throws Exception {
        Map<?, ?> catalog = mapper.readValue(mapper.writeValueAsString(new CatalogItemView(
                "au-sun-blade", "Sun Blade", "WEAPON", 500000L, null, null, Map.of(),
                "RARE", true, "by a paladin")), Map.class);
        assertThat(catalog.get("rarity")).isEqualTo("RARE");
        assertThat(catalog.get("requiresAttunement")).isEqualTo(true);
        assertThat(catalog.get("attunementNote")).isEqualTo("by a paladin");

        Map<?, ?> mundane = mapper.readValue(mapper.writeValueAsString(new ShopItemView(
                "longsword", "Longsword", "WEAPON", 1500L, null, Map.of(), null, null, false,
                null, false, null)), Map.class);
        assertThat(mundane.containsKey("rarity")).isTrue();
        assertThat(mundane.get("rarity")).isNull();
        assertThat(mundane.get("requiresAttunement")).isEqualTo(false);
        assertThat(mundane.get("attunementNote")).isNull();
    }
}
