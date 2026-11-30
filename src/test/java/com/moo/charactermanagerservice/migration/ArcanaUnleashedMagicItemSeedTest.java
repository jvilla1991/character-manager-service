package com.moo.charactermanagerservice.migration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.*;

/**
 * Guards the V68 Arcana Unleashed magic-item seed without a database. The
 * catalog shows these rows by item_key, prices them from the rarity column and
 * prints {@code details.notes} under the inventory line, so a wrong price, a
 * missing tier row, a key that shadows a mundane item or a description that
 * carries markup would all reach the sheet unnoticed.
 */
class ArcanaUnleashedMagicItemSeedTest {

    private static final int ROW_COUNT = 65;

    /** 2024 DMG rarity prices in copper; an artifact has no price. */
    private static final Map<String, Long> PRICE_CP = Map.of(
            "COMMON", 10_000L,
            "UNCOMMON", 40_000L,
            "RARE", 400_000L,
            "VERY_RARE", 4_000_000L,
            "LEGENDARY", 20_000_000L,
            "ARTIFACT", 0L);

    /** The row-counting pattern the other seed tests use. */
    private static final Pattern ANY_ROW = Pattern.compile("^\\('[a-z0-9-]+',.*$", Pattern.MULTILINE);

    /**
     * One seed row, column by column. Strings are matched as
     * {@code '(?:[^']++|'')*+'} so commas and doubled quotes inside a name or
     * the details JSON never split a row.
     */
    private static final Pattern ROW = Pattern.compile(
            "^\\('([a-z0-9-]+)', '((?:[^']++|'')*+)', '([A-Z]+)', (\\d+), (NULL|\\d+(?:\\.\\d+)?), (\\d+\\.\\d), "
                    + "'Arcana Unleashed', '((?:[^']++|'')*+)', '([A-Z_]+)', (TRUE|FALSE), "
                    + "(NULL|'(?:[^']++|'')*+')\\),?$",
            Pattern.MULTILINE);

    private record Row(String key, String name, String category, long costCp, BigDecimal weight,
                       BigDecimal bulk, String details, String rarity, boolean attunement, String note) {}

    private String seed() throws Exception {
        try (InputStream in = getClass()
                .getResourceAsStream("/db/migration/V68__seed_arcana_unleashed_magic_items.sql")) {
            assertThat(in).as("V68 on classpath").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String unquote(String sqlString) {
        return sqlString.replace("''", "'");
    }

    private List<Row> rows() throws Exception {
        Matcher m = ROW.matcher(seed());
        List<Row> rows = new ArrayList<>();
        while (m.find()) {
            String note = m.group(10);
            rows.add(new Row(
                    m.group(1),
                    unquote(m.group(2)),
                    m.group(3),
                    Long.parseLong(m.group(4)),
                    "NULL".equals(m.group(5)) ? null : new BigDecimal(m.group(5)),
                    new BigDecimal(m.group(6)),
                    unquote(m.group(7)),
                    m.group(8),
                    "TRUE".equals(m.group(9)),
                    "NULL".equals(note) ? null : unquote(note.substring(1, note.length() - 1))));
        }
        return rows;
    }

    @Test
    void seedsExactlyTheExpectedRows_andEveryRowParses() throws Exception {
        Matcher any = ANY_ROW.matcher(seed());
        int count = 0;
        while (any.find()) count++;
        assertThat(count).as("rows in the file").isEqualTo(ROW_COUNT);
        // every row line must also fit the strict column pattern
        assertThat(rows()).hasSize(ROW_COUNT);
    }

    @Test
    void everyRow_isFromArcanaUnleashed_withAKnownRarityAndCategory() throws Exception {
        for (Row r : rows()) {
            assertThat(PRICE_CP).as(r.key() + " rarity").containsKey(r.rarity());
            assertThat(r.category()).as(r.key() + " category").isIn("WEAPON", "ARMOR", "GEAR");
        }
        // the strict pattern only matches rows whose source is 'Arcana Unleashed'
        assertThat(seed().split("'Arcana Unleashed'", -1).length - 1).isEqualTo(ROW_COUNT);
    }

    @Test
    void everyPrice_isTheRarityPrice_orHalfOfItForAConsumable() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        for (Row r : rows()) {
            long full = PRICE_CP.get(r.rarity());
            boolean consumable = mapper.readTree(r.details()).path("consumable").asBoolean(false);
            if ("ARTIFACT".equals(r.rarity())) {
                assertThat(r.costCp()).as(r.key() + " artifact price").isZero();
                assertThat(consumable).as(r.key() + " artifact consumable").isFalse();
            } else {
                assertThat(r.costCp()).as(r.key() + " price").isIn(full, full / 2);
                assertThat(r.costCp()).as(r.key() + " consumable price").isEqualTo(consumable ? full / 2 : full);
            }
        }
    }

    @Test
    void everyDescription_isPlainTextInValidJson() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        for (Row r : rows()) {
            JsonNode details = mapper.readTree(r.details());
            assertThat(details.isObject()).as(r.key() + " details object").isTrue();
            String notes = details.path("notes").asText("");
            assertThat(notes).as(r.key() + " notes").isNotBlank();
            assertThat(notes).as(r.key() + " notes markup").doesNotContain("*", "_", "\n", "\t");
            assertThat(details.path("itemType").asText("")).as(r.key() + " itemType").isNotBlank();
        }
    }

    @Test
    void attunementNote_onlyAppearsOnItemsThatRequireAttunement() throws Exception {
        for (Row r : rows()) {
            if (r.note() != null) {
                assertThat(r.attunement()).as(r.key() + " attunement").isTrue();
                assertThat(r.note()).as(r.key() + " note").startsWith("by ");
            }
        }
    }

    @Test
    void bulk_followsTheBulkRulesWeightBands() throws Exception {
        for (Row r : rows()) {
            String expected;
            if (r.weight() == null) expected = "1.0";
            else {
                double w = r.weight().doubleValue();
                expected = w <= 0 ? "0.2" : w <= 2 ? "1.0" : w <= 5 ? "2.0" : w <= 10 ? "3.0" : w <= 35 ? "6.0" : "9.0";
            }
            assertThat(r.bulk()).as(r.key() + " bulk").isEqualByComparingTo(expected);
        }
    }

    @Test
    void seedsTheNamedItems() throws Exception {
        String sql = seed();
        for (String key : new String[] {
                "conjurers-canopy", "spell-component-ring", "boon-companions-bands",
                "dispelling-ammunition", "goading-ammunition", "martialists-quarterstaff",
                "potion-of-dragons-breath", "potion-of-tirelessness", "wand-of-freshness",
                "arcane-chatelaine", "mage-breaker", "namers-needle", "wand-of-teeth",
                "staff-of-the-lost", "tramontane-armor", "workshop-wrecker",
                "diamond-staff", "grave-reaper", "travelers-pearl",
                "queen-ehlissas-marvelous-nightingale", "universal-pantograph"}) {
            assertThat(sql).as(key).contains("('" + key + "',");
        }
    }

    @Test
    void everyTieredFamily_hasOneRowPerTier() throws Exception {
        Set<String> keys = new HashSet<>();
        Map<String, Row> byKey = new HashMap<>();
        for (Row r : rows()) {
            keys.add(r.key());
            byKey.put(r.key(), r);
        }
        Map<String, String> tiers = Map.of(
                "uncommon", "UNCOMMON", "rare", "RARE", "very-rare", "VERY_RARE", "legendary", "LEGENDARY");
        // the five evolving items: Uncommon -> Rare -> Very Rare
        for (String family : new String[] {
                "blossom-rod", "idol-of-good-fortunes", "keyholes-dagger", "staff-of-skulls", "wave-swept-weapon"}) {
            for (String tier : new String[] {"uncommon", "rare", "very-rare"}) {
                String key = family + "-" + tier;
                assertThat(keys).as(key).contains(key);
                assertThat(byKey.get(key).rarity()).as(key + " rarity").isEqualTo(tiers.get(tier));
            }
            assertThat(keys).as(family + " has no untiered or legendary row")
                    .doesNotContain(family, family + "-legendary");
        }
        // the necklace's gemstone sets its rarity: Uncommon, Rare, Very Rare, Legendary
        for (String tier : new String[] {"uncommon", "rare", "very-rare", "legendary"}) {
            String key = "necklace-of-the-beastly-familiar-" + tier;
            assertThat(keys).as(key).contains(key);
            assertThat(byKey.get(key).rarity()).as(key + " rarity").isEqualTo(tiers.get(tier));
        }
    }

    @Test
    void keysAreUnique_andNeverShadowAMundaneItem() throws Exception {
        List<String> keys = new ArrayList<>();
        for (Row r : rows()) keys.add(r.key());
        assertThat(keys).doesNotHaveDuplicates();
        assertThat(keys).doesNotContain(
                "dagger", "quarterstaff", "sickle", "potion-of-healing", "arrows-20", "bolts-20");
    }

    @Test
    void weaponsWithOneBaseWeapon_carryItsDamage() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        Map<String, String> damage = Map.of(
                "martialists-quarterstaff", "1d6 bludgeoning",
                "mage-breaker", "1d4 piercing",
                "namers-needle", "1d4 piercing",
                "grave-reaper", "1d4 slashing",
                "keyholes-dagger-uncommon", "1d4 piercing");
        for (Row r : rows()) {
            JsonNode details = mapper.readTree(r.details());
            if (damage.containsKey(r.key())) {
                assertThat(r.category()).as(r.key()).isEqualTo("WEAPON");
                assertThat(details.path("damage").asText()).as(r.key()).isEqualTo(damage.get(r.key()));
            }
            // one row covers several base items: no single damage die or armor class
            if (r.key().startsWith("wave-swept-weapon") || r.key().equals("tramontane-armor")) {
                assertThat(details.has("damage")).as(r.key() + " damage").isFalse();
                assertThat(details.has("armorClass")).as(r.key() + " armorClass").isFalse();
            }
        }
    }

    @Test
    void magicAmmunition_isGear_andPotionsAreConsumables() throws Exception {
        String sql = seed();
        assertThat(sql).contains("('dispelling-ammunition', 'Dispelling Ammunition', 'GEAR', 20000,");
        assertThat(sql).contains("('goading-ammunition', 'Goading Ammunition', 'GEAR', 20000,");
        assertThat(sql).contains("('potion-of-tirelessness', 'Potion of Tirelessness', 'GEAR', 20000, 0.5, 1.0,");
    }

    @Test
    void fileIsPlainAscii_withNoMarkdown() throws Exception {
        String sql = seed();
        assertThat(sql.chars().allMatch(c -> c == '\n' || c == '\r' || (c >= 32 && c <= 126)))
                .as("ASCII only").isTrue();
        assertThat(sql).doesNotContain("*");
    }

    @Test
    void isASingleInsert_idempotentOnItemKey() throws Exception {
        String sql = seed();
        assertThat(sql.split("INSERT INTO srd_item", -1).length - 1).isEqualTo(1);
        assertThat(sql).contains("ON CONFLICT (item_key) DO NOTHING;");
    }
}
