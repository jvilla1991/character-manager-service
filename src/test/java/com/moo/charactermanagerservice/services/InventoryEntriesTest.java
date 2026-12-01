package com.moo.charactermanagerservice.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moo.charactermanagerservice.models.SrdItem;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The inventory line a catalog item becomes, for the magic-item fields: a
 * mundane item's line is exactly what it always was, and a magic item's line
 * carries its rarity and attunement as a snapshot, like its damage.
 */
class InventoryEntriesTest {

    private final PcJsonColumns json = new PcJsonColumns(new ObjectMapper());

    @Test
    void aMundaneItem_becomesExactlyTheLineItAlwaysDid() {
        SrdItem sword = item("longsword", "Longsword", "WEAPON");
        sword.setWeight(new BigDecimal("3"));
        sword.setBulk(new BigDecimal("3.0"));
        sword.setDetails("{\"damage\":\"1d8 slashing\",\"properties\":[\"versatile (1d10)\"]}");

        Map<String, Object> line = InventoryEntries.newCatalogEntry(sword, 2, 1500L, json);

        assertThat(json.writeObject(line)).isEqualTo("{\"catalogKey\":\"longsword\",\"name\":\"Longsword\","
                + "\"category\":\"weapon\",\"qty\":2,\"unitCostCp\":1500,\"weight\":3,\"bulk\":3.0,"
                + "\"damage\":\"1d8 slashing\",\"properties\":[\"versatile (1d10)\"]}");
    }

    @Test
    void aMagicItem_snapshotsItsRarityAndAttunement() {
        SrdItem cloak = item("au-cloak-of-stars", "Cloak of Stars", "GEAR");
        cloak.setRarity("VERY_RARE");
        cloak.setRequiresAttunement(true);
        cloak.setAttunementNote("  by a spellcaster ");
        cloak.setDetails("{\"notes\":\"Six stars shine on its hem.\"}");

        Map<String, Object> line = InventoryEntries.newCatalogEntry(cloak, 1, null, json);

        assertThat(line)
                .containsEntry("rarity", "VERY_RARE")
                .containsEntry("requiresAttunement", true)
                .containsEntry("attunementNote", "by a spellcaster")
                .containsEntry("notes", "Six stars shine on its hem.")
                .doesNotContainKey("attuned"); // owning an item attunes nobody
    }

    @Test
    void aMagicItemThatNeedsNoAttunement_writesOnlyItsRarity() {
        SrdItem potion = item("au-potion-of-clarity", "Potion of Clarity", "GEAR");
        potion.setRarity("COMMON");
        potion.setAttunementNote("by anyone"); // a note says nothing without the requirement

        Map<String, Object> line = InventoryEntries.newCatalogEntry(potion, 1, null, json);

        assertThat(line).containsEntry("rarity", "COMMON")
                .doesNotContainKeys("requiresAttunement", "attunementNote", "attuned");
    }

    @Test
    void theDetails_neverDecideRarityOrAttunement() {
        SrdItem magic = item("au-sun-blade", "Sun Blade", "WEAPON");
        magic.setRarity("RARE");
        magic.setRequiresAttunement(true);
        magic.setDetails("{\"rarity\":\"COMMON\",\"requiresAttunement\":false,"
                + "\"attunementNote\":\"by a rogue\",\"attuned\":true,\"damage\":\"1d8 radiant\"}");

        Map<String, Object> line = InventoryEntries.newCatalogEntry(magic, 1, null, json);

        assertThat(line)
                .containsEntry("rarity", "RARE")
                .containsEntry("requiresAttunement", true)
                .containsEntry("damage", "1d8 radiant")
                .doesNotContainKeys("attunementNote", "attuned");

        // the same details on a mundane row add none of the four keys
        SrdItem mundane = item("longsword", "Longsword", "WEAPON");
        mundane.setDetails(magic.getDetails());
        assertThat(InventoryEntries.newCatalogEntry(mundane, 1, null, json))
                .doesNotContainKeys("rarity", "requiresAttunement", "attunementNote", "attuned");
    }

    @Test
    void stackingOntoAHeldLine_keepsThatLineAsItIs() {
        SrdItem magic = item("au-sun-blade", "Sun Blade", "WEAPON");
        magic.setRarity("RARE");
        magic.setRequiresAttunement(true);
        var inventory = json.parse("[{\"catalogKey\":\"au-sun-blade\",\"name\":\"Sun Blade\",\"qty\":1,"
                + "\"rarity\":\"RARE\",\"requiresAttunement\":true,\"attuned\":true}]");

        InventoryEntries.addCatalogItem(inventory, magic, 1, null, json);

        assertThat(inventory).hasSize(1);
        assertThat(inventory.get(0)).containsEntry("qty", 2).containsEntry("attuned", true);
    }

    @Test
    void aCatalogItem_neverStacksOntoADroppedLine() {
        SrdItem magic = item("au-sun-blade", "Sun Blade", "WEAPON");
        magic.setRarity("RARE");
        magic.setRequiresAttunement(true);
        var inventory = json.parse("[{\"catalogKey\":\"au-sun-blade\",\"name\":\"Sun Blade\",\"qty\":1,"
                + "\"rarity\":\"RARE\",\"requiresAttunement\":true,\"status\":\"dropped\"}]");

        InventoryEntries.addCatalogItem(inventory, magic, 1, 400000L, json);

        assertThat(inventory).hasSize(2);
        assertThat(inventory.get(0)).containsEntry("qty", 1).containsEntry("status", "dropped");
        assertThat(inventory.get(1)).containsEntry("qty", 1).containsEntry("unitCostCp", 400000L)
                .doesNotContainKey("status");
    }

    @Test
    void aCatalogItem_skipsADroppedLine_andStacksOntoTheHeldOneAfterIt() {
        SrdItem sword = item("longsword", "Longsword", "WEAPON");
        var inventory = json.parse("[{\"catalogKey\":\"longsword\",\"name\":\"Longsword\",\"qty\":2,\"status\":\"dropped\"},"
                + "{\"catalogKey\":\"longsword\",\"name\":\"Longsword\",\"qty\":1}]");

        InventoryEntries.addCatalogItem(inventory, sword, 3, null, json);

        assertThat(inventory).hasSize(2);
        assertThat(inventory.get(0)).containsEntry("qty", 2).containsEntry("status", "dropped");
        assertThat(inventory.get(1)).containsEntry("qty", 4).doesNotContainKey("status");
    }

    // --- custom items ---

    @Test
    void aMundaneCustomItem_becomesExactlyTheLineItAlwaysDid() {
        Map<String, Object> line = InventoryEntries.newCustomEntry("Flametongue", "weapon", 1, 500000L,
                new BigDecimal("3"), new BigDecimal("4"), " 1d8 slashing ", null, " Ignites. ",
                null, false, null);

        assertThat(json.writeObject(line)).isEqualTo("{\"name\":\"Flametongue\",\"category\":\"weapon\","
                + "\"qty\":1,\"unitCostCp\":500000,\"weight\":3,\"bulk\":4,"
                + "\"damage\":\"1d8 slashing\",\"notes\":\"Ignites.\"}");
    }

    @Test
    void aCustomMagicItem_carriesItsRarityAndAttunement_afterItsStats() {
        Map<String, Object> line = InventoryEntries.newCustomEntry("Cloak of Stars", null, 1, null,
                null, null, null, null, "Six stars.", "VERY_RARE", true, "by a spellcaster");

        assertThat(json.writeObject(line)).isEqualTo("{\"name\":\"Cloak of Stars\",\"category\":\"gear\","
                + "\"qty\":1,\"bulk\":1,\"notes\":\"Six stars.\",\"rarity\":\"VERY_RARE\","
                + "\"requiresAttunement\":true,\"attunementNote\":\"by a spellcaster\"}");
    }

    @Test
    void aBoughtCustomItem_stacksOnlyOntoALineOfTheSameRarityAndAttunement() {
        var inventory = json.parse("[{\"name\":\"Charm\",\"category\":\"gear\",\"qty\":1,\"bulk\":1,"
                + "\"rarity\":\"COMMON\"}]");

        // same name and stats, another rarity: its own line
        InventoryEntries.addCustomItem(inventory, InventoryEntries.newCustomEntry(
                "Charm", "gear", 1, null, null, null, null, null, null, "RARE", false, null));
        // same rarity, but this one must be attuned: its own line
        InventoryEntries.addCustomItem(inventory, InventoryEntries.newCustomEntry(
                "Charm", "gear", 1, null, null, null, null, null, null, "COMMON", true, null));
        // no rarity at all: its own line
        InventoryEntries.addCustomItem(inventory, InventoryEntries.newCustomEntry(
                "Charm", "gear", 1, null, null, null, null, null, null, null, false, null));
        assertThat(inventory).hasSize(4);

        // the very same item: stacked
        InventoryEntries.addCustomItem(inventory, InventoryEntries.newCustomEntry(
                "Charm", "gear", 2, null, null, null, null, null, null, "COMMON", false, null));
        assertThat(inventory).hasSize(4);
        assertThat(inventory.get(0)).containsEntry("qty", 3).containsEntry("rarity", "COMMON");
    }

    private static SrdItem item(String key, String name, String category) {
        SrdItem item = new SrdItem();
        item.setItemKey(key);
        item.setName(name);
        item.setCategory(category);
        item.setCostCp(100L);
        return item;
    }
}
