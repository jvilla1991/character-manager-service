package com.moo.charactermanagerservice.migration;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.*;

/**
 * Guards the V70 rules fixes to the V68 Arcana Unleashed magic items without
 * a database. V70 edits text with replace(), which silently changes nothing
 * when the old words are not in the row, so every replaced phrase is checked
 * against the V68 row it targets.
 */
class ArcanaMagicItemRulesFixTest {

    private static final String SQL_STRING = "'((?:[^']|'')*)'";

    private static final Pattern UPDATE = Pattern.compile(
            "UPDATE srd_item SET (.*?)\\s*WHERE item_key = '([a-z0-9-]+)';", Pattern.DOTALL);
    private static final Pattern SET_NAME = Pattern.compile("name = " + SQL_STRING);
    private static final Pattern REPLACE = Pattern.compile(
            "replace\\(details,\\s*" + SQL_STRING + ",\\s*" + SQL_STRING + "\\)");
    private static final Pattern V68_ROW = Pattern.compile("^\\('([a-z0-9-]+)', (.*)$", Pattern.MULTILINE);

    /** The book's tier names (Arcana Unleashed, Ready-Made Evolving Magic Items). */
    private static final Map<String, String> EVOLVING_NAMES = Map.ofEntries(
            Map.entry("blossom-rod-uncommon", "Budding Blossom Rod"),
            Map.entry("blossom-rod-rare", "Flowering Blossom Rod"),
            Map.entry("blossom-rod-very-rare", "Somniferous Blossom Rod"),
            Map.entry("idol-of-good-fortunes-uncommon", "Blemished Idol of Good Fortunes"),
            Map.entry("idol-of-good-fortunes-rare", "Tarnished Idol of Good Fortunes"),
            Map.entry("idol-of-good-fortunes-very-rare", "Golden Idol of Good Fortunes"),
            Map.entry("keyholes-dagger-uncommon", "Three Keyholes Dagger"),
            Map.entry("keyholes-dagger-rare", "Ten Keyholes Dagger"),
            Map.entry("keyholes-dagger-very-rare", "Many Keyholes Dagger"),
            Map.entry("staff-of-skulls-uncommon", "Ominous Staff of Skulls"),
            Map.entry("staff-of-skulls-rare", "Chattering Staff of Skulls"),
            Map.entry("staff-of-skulls-very-rare", "Pulverizing Staff of Skulls"),
            Map.entry("wave-swept-weapon-uncommon", "Barnacled Wave-Swept Weapon"),
            Map.entry("wave-swept-weapon-rare", "Aquatic Wave-Swept Weapon"),
            Map.entry("wave-swept-weapon-very-rare", "Ascendant Wave-Swept Weapon"));

    private record Update(String key, String name, List<String[]> replaces) {}

    private String read(String file) throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/db/migration/" + file)) {
            assertThat(in).as(file + " on classpath").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String unquote(String sqlString) {
        return sqlString.replace("''", "'");
    }

    private List<Update> updates() throws Exception {
        List<Update> updates = new ArrayList<>();
        Matcher m = UPDATE.matcher(read("V70__arcana_magic_item_rules_fixes.sql"));
        while (m.find()) {
            Matcher name = SET_NAME.matcher(m.group(1));
            List<String[]> replaces = new ArrayList<>();
            Matcher r = REPLACE.matcher(m.group(1));
            while (r.find()) replaces.add(new String[] {unquote(r.group(1)), unquote(r.group(2))});
            updates.add(new Update(m.group(2), name.find() ? unquote(name.group(1)) : null, replaces));
        }
        return updates;
    }

    /** item_key -> the rest of its V68 row line, quotes still doubled. */
    private Map<String, String> v68Rows() throws Exception {
        Map<String, String> rows = new HashMap<>();
        Matcher m = V68_ROW.matcher(read("V68__seed_arcana_unleashed_magic_items.sql"));
        while (m.find()) rows.put(m.group(1), m.group(2));
        return rows;
    }

    @Test
    void everyUpdate_targetsAV68Row() throws Exception {
        Map<String, String> v68 = v68Rows();
        List<Update> updates = updates();
        assertThat(updates).hasSize(18);
        String sql = read("V70__arcana_magic_item_rules_fixes.sql");
        assertThat(sql.split("UPDATE srd_item", -1).length - 1).as("every UPDATE parsed").isEqualTo(18);
        for (Update u : updates) assertThat(v68).as(u.key()).containsKey(u.key());
    }

    @Test
    void everyReplacedPhrase_isInTheV68Row_soTheUpdateChangesIt() throws Exception {
        Map<String, String> v68 = v68Rows();
        for (Update u : updates()) {
            assertThat(u.replaces()).as(u.key() + " replaces").hasSize(1);
            for (String[] r : u.replaces()) {
                String row = unquote(v68.get(u.key()));
                assertThat(row).as(u.key() + " old text").contains(r[0]);
                assertThat(row).as(u.key() + " new text not already there").doesNotContain(r[1]);
                assertThat(r[1]).as(u.key() + " new text markup").doesNotContain("*", "_", "\n", "\t");
            }
        }
    }

    @Test
    void evolvingItems_takeTheBooksTierNames() throws Exception {
        Map<String, String> renamed = new HashMap<>();
        for (Update u : updates()) if (u.name() != null) renamed.put(u.key(), u.name());
        assertThat(renamed).isEqualTo(EVOLVING_NAMES);
    }

    @Test
    void magicAmmunition_isAWeaponItemType() throws Exception {
        for (Update u : updates()) {
            if (u.key().endsWith("-ammunition")) {
                assertThat(u.replaces().get(0)).containsExactly("\"itemType\":\"Ammunition\"", "\"itemType\":\"Weapon\"");
            }
        }
    }

    @Test
    void fileIsPlainAscii_withNoMarkdown() throws Exception {
        String sql = read("V70__arcana_magic_item_rules_fixes.sql");
        assertThat(sql.chars().allMatch(c -> c == '\n' || c == '\r' || (c >= 32 && c <= 126)))
                .as("ASCII only").isTrue();
        assertThat(sql).doesNotContain("*");
    }
}
