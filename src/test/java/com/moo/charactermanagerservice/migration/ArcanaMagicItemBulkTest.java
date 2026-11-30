package com.moo.charactermanagerservice.migration;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.*;

/**
 * Guards the V71 Darker Dungeons bulk pass over the V68 Arcana Unleashed
 * magic items without a database: V68's bulk with V71 laid on top must give
 * every row a rating on the DD scale, and every magic version of a mundane
 * item must carry that item's official V22 rating.
 */
class ArcanaMagicItemBulkTest {

    private static final String SQL_STRING = "'(?:[^']|'')*'";

    /** key, name, category, cost, weight, bulk, source, details. */
    private static final Pattern V68_ROW = Pattern.compile(
            "^\\('([a-z0-9-]+)', " + SQL_STRING + ", '([A-Z_]+)', \\d+, (?:[0-9.]+|NULL), ([0-9.]+), "
                    + "'Arcana Unleashed', '((?:[^']|'')*)'",
            Pattern.MULTILINE);
    private static final Pattern VALUE = Pattern.compile("\\('([a-z0-9-]+)',\\s+([0-9.]+)\\)");
    private static final Pattern NOTES_LEAD = Pattern.compile("\"notes\":\"([^.]+)\\.");

    private static final Set<BigDecimal> DD_SCALE = Set.of(
            new BigDecimal("0.2"), new BigDecimal("1"), new BigDecimal("2"),
            new BigDecimal("3"), new BigDecimal("6"), new BigDecimal("9"));

    /** What V71 sets, and why (see the migration header). */
    private static final Map<String, String> EXPECTED_V71 = Map.ofEntries(
            Map.entry("martialists-quarterstaff", "3"),
            Map.entry("dissuader", "3"),
            Map.entry("staff-of-the-lost", "3"),
            Map.entry("diamond-staff", "3"),
            Map.entry("staff-of-skulls-uncommon", "3"),
            Map.entry("staff-of-skulls-rare", "3"),
            Map.entry("staff-of-skulls-very-rare", "3"),
            Map.entry("wave-swept-weapon-uncommon", "3"),
            Map.entry("wave-swept-weapon-rare", "3"),
            Map.entry("wave-swept-weapon-very-rare", "3"),
            Map.entry("tramontane-armor", "6"),
            Map.entry("conjurers-canopy", "3"),
            Map.entry("sweeping-broom", "3"),
            Map.entry("universal-pantograph", "6"),
            Map.entry("bellows-of-strangulation", "2"),
            Map.entry("spell-slingers-puppet", "2"),
            Map.entry("dream-weaver", "2"),
            Map.entry("evergreen-fertilizer", "0.2"));

    private record Row(String category, BigDecimal bulk, String lead) {}

    private String read(String file) throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/db/migration/" + file)) {
            assertThat(in).as(file + " on classpath").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private Map<String, Row> v68Rows() throws Exception {
        Map<String, Row> rows = new LinkedHashMap<>();
        Matcher m = V68_ROW.matcher(read("V68__seed_arcana_unleashed_magic_items.sql"));
        while (m.find()) {
            Matcher lead = NOTES_LEAD.matcher(m.group(4));
            assertThat(lead.find()).as(m.group(1) + " notes lead").isTrue();
            rows.put(m.group(1), new Row(m.group(2), new BigDecimal(m.group(3)), lead.group(1)));
        }
        return rows;
    }

    private Map<String, BigDecimal> values(String file) throws Exception {
        Map<String, BigDecimal> values = new HashMap<>();
        Matcher m = VALUE.matcher(read(file));
        while (m.find()) {
            assertThat(values.put(m.group(1), new BigDecimal(m.group(2)))).as(m.group(1) + " listed once").isNull();
        }
        return values;
    }

    /** item_key -> bulk once V71 has run over the V68 seed. */
    private Map<String, BigDecimal> bulkAfterV71() throws Exception {
        Map<String, BigDecimal> bulk = new LinkedHashMap<>();
        v68Rows().forEach((key, row) -> bulk.put(key, row.bulk()));
        bulk.putAll(values("V71__arcana_magic_item_bulk.sql"));
        return bulk;
    }

    @Test
    void v71_setsExactlyTheExpectedRows_andEachOneChanges() throws Exception {
        Map<String, Row> v68 = v68Rows();
        assertThat(v68).hasSize(65);
        Map<String, BigDecimal> v71 = values("V71__arcana_magic_item_bulk.sql");
        Map<String, String> actual = new HashMap<>();
        v71.forEach((key, bulk) -> actual.put(key, bulk.stripTrailingZeros().toPlainString()));
        assertThat(actual).isEqualTo(EXPECTED_V71);
        for (Map.Entry<String, BigDecimal> e : v71.entrySet()) {
            assertThat(v68).as(e.getKey()).containsKey(e.getKey());
            assertThat(e.getValue()).as(e.getKey() + " changes").isNotEqualByComparingTo(v68.get(e.getKey()).bulk());
        }
    }

    @Test
    void everyItem_endsOnTheDarkerDungeonsScale() throws Exception {
        Map<String, BigDecimal> bulk = bulkAfterV71();
        assertThat(bulk).hasSize(65);
        bulk.forEach((key, value) -> assertThat(DD_SCALE).as(key).anyMatch(s -> s.compareTo(value) == 0));
    }

    @Test
    void magicVersionsOfMundaneItems_carryTheOfficialRating() throws Exception {
        Map<String, BigDecimal> v22 = values("V22__srd_item_bulk.sql");
        Map<String, BigDecimal> bulk = bulkAfterV71();
        Map<String, String> twinByLead = Map.of(
                "Staff", "quarterstaff",
                "Weapon (Quarterstaff)", "quarterstaff",
                "Weapon (Dagger)", "dagger",
                "Weapon (Sickle)", "sickle");
        int checked = 0;
        for (Map.Entry<String, Row> e : v68Rows().entrySet()) {
            String twin = twinByLead.get(e.getValue().lead());
            if (twin == null) continue;
            assertThat(bulk.get(e.getKey())).as(e.getKey() + " like a " + twin).isEqualByComparingTo(v22.get(twin));
            checked++;
        }
        assertThat(checked).as("6 staffs, 1 quarterstaff, 5 daggers, 1 sickle").isEqualTo(13);
    }

    @Test
    void ringsAndAmmunitionAreTiny_wandsRodsAndPotionsAreSmall() throws Exception {
        Map<String, BigDecimal> bulk = bulkAfterV71();
        for (Map.Entry<String, Row> e : v68Rows().entrySet()) {
            String lead = e.getValue().lead();
            BigDecimal value = bulk.get(e.getKey());
            if (lead.equals("Ring") || lead.startsWith("Weapon (any Ammunition)")) {
                assertThat(value).as(e.getKey()).isEqualByComparingTo("0.2");
            }
            if (lead.equals("Wand") || lead.equals("Rod") || lead.equals("Potion")) {
                assertThat(value).as(e.getKey()).isEqualByComparingTo("1");
            }
        }
    }

    @Test
    void fileIsPlainAscii() throws Exception {
        String sql = read("V71__arcana_magic_item_bulk.sql");
        assertThat(sql.chars().allMatch(c -> c == '\n' || c == '\r' || (c >= 32 && c <= 126)))
                .as("ASCII only").isTrue();
    }
}
