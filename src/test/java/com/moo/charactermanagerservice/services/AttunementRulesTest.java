package com.moo.charactermanagerservice.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The attunement rules on their own: what may be attuned, the limit of three,
 * and the cleaning of an inventory a client wrote.
 */
class AttunementRulesTest {

    private static final String LIMIT = "Already attuned to 3 items. End one attunement first.";
    private static final String STALE = "Inventory changed. Refresh and try again.";

    private final PcJsonColumns json = new PcJsonColumns(new ObjectMapper());

    /** A magic item line that requires attunement. */
    private static String item(String name, boolean attuned) {
        return "{\"name\":\"" + name + "\",\"qty\":1,\"rarity\":\"RARE\",\"requiresAttunement\":true"
                + (attuned ? ",\"attuned\":true" : "") + "}";
    }

    private List<Map<String, Object>> inventory(String... lines) {
        return json.parse("[" + String.join(",", lines) + "]");
    }

    private static void assertRefused(Runnable call, int status, String reason) {
        assertThatThrownBy(call::run)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException refusal = (ResponseStatusException) e;
                    assertThat(refusal.getStatusCode().value()).isEqualTo(status);
                    assertThat(refusal.getReason()).isEqualTo(reason);
                });
    }

    // --- attuning one line ---

    @Test
    void attunes_aLineThatRequiresAttunement() {
        List<Map<String, Object>> held = inventory("{\"name\":\"Torch\",\"qty\":1}", item("Ring of Stars", false));

        assertThat(AttunementRules.setAttuned(held, 1, "Ring of Stars", true)).isTrue();

        assertThat(held.get(1)).containsEntry("attuned", true);
        assertThat(held.get(0)).doesNotContainKey("attuned");
        assertThat(AttunementRules.attunedCount(held)).isEqualTo(1);
    }

    @Test
    void refuses_aLineThatDoesNotRequireAttunement() {
        List<Map<String, Object>> held = inventory("{\"name\":\"Torch\",\"qty\":1}",
                "{\"name\":\"Potion of Clarity\",\"qty\":1,\"rarity\":\"COMMON\"}",
                "{\"name\":\"Odd Ring\",\"qty\":1,\"requiresAttunement\":\"yes\"}");

        assertRefused(() -> AttunementRules.setAttuned(held, 0, "Torch", true),
                400, "This item does not require attunement");
        assertRefused(() -> AttunementRules.setAttuned(held, 1, "Potion of Clarity", true),
                400, "This item does not require attunement");
        // only the boolean true counts as the requirement
        assertRefused(() -> AttunementRules.setAttuned(held, 2, "Odd Ring", true),
                400, "This item does not require attunement");
        assertThat(held).noneMatch(line -> line.containsKey("attuned"));
    }

    @Test
    void refuses_aDroppedLine() {
        List<Map<String, Object>> held = inventory(
                "{\"name\":\"Ring of Stars\",\"qty\":1,\"requiresAttunement\":true,\"status\":\"dropped\"}");

        assertRefused(() -> AttunementRules.setAttuned(held, 0, "Ring of Stars", true),
                409, "Dropped items cannot be attuned");
        assertThat(held.get(0)).doesNotContainKey("attuned");
    }

    @Test
    void refuses_aFourthAttunement() {
        List<Map<String, Object>> held = inventory(item("Ring", true), item("Cloak", true),
                item("Staff", true), item("Helm", false));

        assertRefused(() -> AttunementRules.setAttuned(held, 3, "Helm", true), 409, LIMIT);

        assertThat(held.get(3)).doesNotContainKey("attuned");
        assertThat(AttunementRules.attunedCount(held)).isEqualTo(3);
    }

    @Test
    void theThirdAttunement_isStillAllowed_andEndingOneMakesRoom() {
        List<Map<String, Object>> held = inventory(item("Ring", true), item("Cloak", true),
                item("Staff", false), item("Helm", false));

        assertThat(AttunementRules.setAttuned(held, 2, "Staff", true)).isTrue();
        assertRefused(() -> AttunementRules.setAttuned(held, 3, "Helm", true), 409, LIMIT);

        assertThat(AttunementRules.setAttuned(held, 0, "Ring", false)).isTrue();
        assertThat(held.get(0)).doesNotContainKey("attuned");
        assertThat(AttunementRules.setAttuned(held, 3, "Helm", true)).isTrue();
        assertThat(AttunementRules.attunedCount(held)).isEqualTo(3);
    }

    @Test
    void endingAnAttunement_isAlwaysAllowed() {
        List<Map<String, Object>> held = inventory(
                // stored before the rules existed: attuned, yet dropped / needing none
                "{\"name\":\"Lost Ring\",\"requiresAttunement\":true,\"status\":\"dropped\",\"attuned\":true}",
                "{\"name\":\"Torch\",\"attuned\":true}",
                item("Cloak", false));

        assertThat(AttunementRules.setAttuned(held, 0, "Lost Ring", false)).isTrue();
        assertThat(AttunementRules.setAttuned(held, 1, "Torch", false)).isTrue();
        // nothing to end is no error and no change
        assertThat(AttunementRules.setAttuned(held, 2, "Cloak", false)).isFalse();
        assertThat(held).noneMatch(line -> line.containsKey("attuned"));
    }

    @Test
    void attuningALineThatAlreadyIs_changesNothing_evenAtTheLimit() {
        List<Map<String, Object>> held = inventory(item("Ring", true), item("Cloak", true), item("Staff", true));

        assertThat(AttunementRules.setAttuned(held, 1, "Cloak", true)).isFalse();

        assertThat(AttunementRules.attunedCount(held)).isEqualTo(3);
    }

    @Test
    void aPositionOrNameThatMoved_isAConflict() {
        List<Map<String, Object>> held = inventory(item("Ring", false), item("Cloak", false));

        assertRefused(() -> AttunementRules.setAttuned(held, 2, "Cloak", true), 409, STALE);
        assertRefused(() -> AttunementRules.setAttuned(held, -1, "Ring", true), 409, STALE);
        assertRefused(() -> AttunementRules.setAttuned(held, null, "Ring", true), 409, STALE);
        // the line at that position is another item now
        assertRefused(() -> AttunementRules.setAttuned(held, 0, "Cloak", true), 409, STALE);
        assertRefused(() -> AttunementRules.setAttuned(held, 0, null, true), 409, STALE);
        // ending an attunement is checked the same way
        assertRefused(() -> AttunementRules.setAttuned(held, 0, "Cloak", false), 409, STALE);
        assertThat(held).noneMatch(line -> line.containsKey("attuned"));
    }

    @Test
    void anAttunementThatCannotStand_doesNotCountTowardTheLimit() {
        List<Map<String, Object>> held = inventory(item("Ring", true), item("Cloak", true),
                "{\"name\":\"Lost Staff\",\"requiresAttunement\":true,\"status\":\"dropped\",\"attuned\":true}",
                item("Helm", false));

        assertThat(AttunementRules.attunedCount(held)).isEqualTo(2);
        assertThat(AttunementRules.setAttuned(held, 3, "Helm", true)).isTrue();
    }

    @Test
    void clear_endsALinesAttunement_andLeavesTheRestOfIt() {
        Map<String, Object> line = inventory(item("Ring", true)).get(0);

        AttunementRules.clear(line);

        assertThat(line).doesNotContainKey("attuned")
                .containsEntry("requiresAttunement", true).containsEntry("rarity", "RARE");
    }

    // --- cleaning an inventory a client wrote ---

    @Test
    void normalize_returnsAnInventoryWithoutAttunement_asTheVerySameText() {
        // odd spacing, key order and number forms: none of it is touched
        String mundane = "[ {\"qty\":2,  \"name\":\"Longsword\", \"weight\":3.0, \"bulk\":3.00,"
                + "\"properties\":[\"versatile (1d10)\"]},\n {\"name\":\"Torch\",\"qty\":1e1} ]";

        assertThat(AttunementRules.normalizeJson(mundane)).isSameAs(mundane);

        String unattuned = "[" + item("Ring of Stars", false) + "]";
        assertThat(AttunementRules.normalizeJson(unattuned)).isSameAs(unattuned);
    }

    @Test
    void normalize_returnsAValidAttunement_asTheVerySameText() {
        String held = "[ " + item("Ring", true) + " , " + item("Cloak", true) + ", " + item("Staff", true) + " ]";

        assertThat(AttunementRules.normalizeJson(held)).isSameAs(held);
    }

    @Test
    void normalize_toleratesNullBlankAndTextThatIsNoInventory() {
        assertThat(AttunementRules.normalizeJson(null)).isNull();
        assertThat(AttunementRules.normalizeJson("")).isEmpty();
        assertThat(AttunementRules.normalizeJson("   ")).isEqualTo("   ");
        assertThat(AttunementRules.normalizeJson("[]")).isEqualTo("[]");
        for (String legacy : List.of("not json", "{\"attuned\":true}", "[{\"name\":", "null", "\"attuned\"", "7")) {
            assertThat(AttunementRules.normalizeJson(legacy)).isSameAs(legacy);
        }
        // entries that are not item lines are stepped over
        String mixed = "[\"Torch\",null,7,[\"attuned\"]," + item("Ring", true) + "]";
        assertThat(AttunementRules.normalizeJson(mixed)).isSameAs(mixed);
    }

    @Test
    void normalize_endsAttunement_onADroppedLine_andOnOneThatNeedsNone() {
        String sent = "[" + item("Ring", true)
                + ",{\"name\":\"Lost Cloak\",\"requiresAttunement\":true,\"status\":\"dropped\",\"attuned\":true}"
                + ",{\"name\":\"Torch\",\"qty\":1,\"attuned\":true}"
                + ",{\"name\":\"Odd Staff\",\"requiresAttunement\":\"true\",\"attuned\":true}]";

        List<Map<String, Object>> cleaned = json.parse(AttunementRules.normalizeJson(sent));

        assertThat(cleaned).hasSize(4);
        assertThat(cleaned.get(0)).containsEntry("attuned", true);
        assertThat(cleaned.get(1)).doesNotContainKey("attuned").containsEntry("status", "dropped");
        assertThat(cleaned.get(2)).doesNotContainKey("attuned").containsEntry("name", "Torch");
        assertThat(cleaned.get(3)).doesNotContainKey("attuned");
    }

    @Test
    void normalize_removesAnythingButTrue_underTheKey() {
        for (String junk : List.of("false", "null", "\"yes\"", "1", "\"true\"", "[true]", "{\"on\":true}")) {
            String sent = "[{\"name\":\"Ring\",\"requiresAttunement\":true,\"attuned\":" + junk + "}]";

            assertThat(AttunementRules.normalizeJson(sent))
                    .as("attuned: " + junk)
                    .isEqualTo("[{\"name\":\"Ring\",\"requiresAttunement\":true}]");
        }
    }

    @Test
    void normalize_seesTheKey_howeverItIsEscaped() {
        // "attuned" is "attuned" to every JSON reader
        String key = "\\" + "u0061ttuned";
        String sent = "[{\"name\":\"Torch\",\"" + key + "\":true}]";

        assertThat(AttunementRules.normalizeJson(sent)).isEqualTo("[{\"name\":\"Torch\"}]");
    }

    @Test
    void normalize_rejectsMoreThanThreeAttunements() {
        String four = "[" + item("Ring", true) + "," + item("Cloak", true) + ","
                + item("Staff", true) + "," + item("Helm", true) + "]";

        assertRefused(() -> AttunementRules.normalizeJson(four), 400, LIMIT);
    }

    @Test
    void normalize_countsOnlyTheAttunementsThatStand() {
        // four flags, but one sits on a dropped line: three stand, and the save goes through
        String sent = "[" + item("Ring", true) + "," + item("Cloak", true) + "," + item("Staff", true)
                + ",{\"name\":\"Lost Helm\",\"requiresAttunement\":true,\"status\":\"dropped\",\"attuned\":true}]";

        List<Map<String, Object>> cleaned = json.parse(AttunementRules.normalizeJson(sent));

        assertThat(AttunementRules.attunedCount(cleaned)).isEqualTo(3);
        assertThat(cleaned.get(3)).doesNotContainKey("attuned");
    }

    @Test
    void normalize_keepsEveryOtherValueAsWritten_whenItHasToRewrite() {
        String sent = "[{\"name\":\"Torch\",\"weight\":1.0,\"bulk\":0.20,\"qty\":3,\"attuned\":true,"
                + "\"unitCostCp\":12345678901,\"properties\":[\"light\",2.50],\"notes\":\"café \\\"lit\\\"\"}]";

        assertThat(AttunementRules.normalizeJson(sent)).isEqualTo(
                "[{\"name\":\"Torch\",\"weight\":1.0,\"bulk\":0.20,\"qty\":3,"
                        + "\"unitCostCp\":12345678901,\"properties\":[\"light\",2.50],\"notes\":\"café \\\"lit\\\"\"}]");
    }
}
