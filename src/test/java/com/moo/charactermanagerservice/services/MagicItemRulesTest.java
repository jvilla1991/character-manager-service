package com.moo.charactermanagerservice.services;

import com.moo.charactermanagerservice.models.CuratedLootItem;
import com.moo.charactermanagerservice.models.SessionLootItem;
import com.moo.charactermanagerservice.models.ShopItem;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The rarity and attunement a DM may write on a custom item, and how they are stored. */
class MagicItemRulesTest {

    private static void assertRefused(Runnable call, String reason) {
        assertThatThrownBy(call::run)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException refusal = (ResponseStatusException) e;
                    assertThat(refusal.getStatusCode().value()).isEqualTo(400);
                    assertThat(refusal.getReason()).isEqualTo(reason);
                });
    }

    // --- rarity spellings ---

    @Test
    void aRarity_isReadInAnyLetterCase_withSpacesOrHyphensForTheUnderscore() {
        assertThat(MagicItemRules.canonicalRarity("COMMON")).isEqualTo("COMMON");
        assertThat(MagicItemRules.canonicalRarity("uncommon")).isEqualTo("UNCOMMON");
        assertThat(MagicItemRules.canonicalRarity(" Rare ")).isEqualTo("RARE");
        assertThat(MagicItemRules.canonicalRarity("very rare")).isEqualTo("VERY_RARE");
        assertThat(MagicItemRules.canonicalRarity("Very-Rare")).isEqualTo("VERY_RARE");
        assertThat(MagicItemRules.canonicalRarity("VERY_RARE")).isEqualTo("VERY_RARE");
        assertThat(MagicItemRules.canonicalRarity("very  rare")).isEqualTo("VERY_RARE");
        assertThat(MagicItemRules.canonicalRarity("Legendary")).isEqualTo("LEGENDARY");
        assertThat(MagicItemRules.canonicalRarity("artifact")).isEqualTo("ARTIFACT");
    }

    @Test
    void noRarity_isAMundaneItem() {
        assertThat(MagicItemRules.canonicalRarity(null)).isNull();
        assertThat(MagicItemRules.canonicalRarity("")).isNull();
        assertThat(MagicItemRules.canonicalRarity("   ")).isNull();
    }

    @Test
    void anUnknownRarity_isRefused() {
        String reason = "rarity must be one of common, uncommon, rare, very rare, legendary, artifact";
        assertRefused(() -> MagicItemRules.canonicalRarity("mythic"), reason);
        assertRefused(() -> MagicItemRules.canonicalRarity("veryrare"), reason);
        assertRefused(() -> MagicItemRules.canonicalRarity("rare!"), reason);
        assertRefused(() -> MagicItemRules.validate(false, "epic", null, null), reason);
    }

    // --- validation ---

    @Test
    void aCustomLine_mayCarryAllThree_orNone() {
        assertThatCode(() -> {
            MagicItemRules.validate(false, null, null, null);
            MagicItemRules.validate(false, "", false, " ");
            MagicItemRules.validate(false, "rare", null, null);
            MagicItemRules.validate(false, "very rare", true, "by a wizard");
            MagicItemRules.validate(false, null, true, null); // attunement without a rarity is the DM's call
            MagicItemRules.validate(false, "legendary", true, "x".repeat(120));
        }).doesNotThrowAnyException();
    }

    @Test
    void aNote_needsTheItemToRequireAttunement_andFitsIn120Characters() {
        assertRefused(() -> MagicItemRules.validate(false, "rare", null, "by a wizard"),
                "attunementNote applies only to an item that requires attunement");
        assertRefused(() -> MagicItemRules.validate(false, "rare", false, "by a wizard"),
                "attunementNote applies only to an item that requires attunement");
        assertRefused(() -> MagicItemRules.validate(false, "rare", true, "x".repeat(121)),
                "attunementNote must be 120 characters or fewer");
        // the length is the note's own, without the spaces around it
        assertThatCode(() -> MagicItemRules.validate(false, "rare", true, "  " + "x".repeat(120) + "  "))
                .doesNotThrowAnyException();
    }

    @Test
    void aCatalogLine_refusesAllThree_likeItsOtherAttributes() {
        String reason = "rarity/requiresAttunement/attunementNote apply to custom items only "
                + "— catalog items take theirs from the catalog";
        assertRefused(() -> MagicItemRules.validate(true, "rare", null, null), reason);
        assertRefused(() -> MagicItemRules.validate(true, null, true, null), reason);
        assertRefused(() -> MagicItemRules.validate(true, null, null, "by a wizard"), reason);
        // sending nothing, blanks, or an explicit "no attunement" claims nothing
        assertThatCode(() -> {
            MagicItemRules.validate(true, null, null, null);
            MagicItemRules.validate(true, " ", false, "");
        }).doesNotThrowAnyException();
    }

    // --- storing and copying ---

    @Test
    void apply_storesTheCanonicalRarity_andATrimmedNote() {
        ShopItem line = new ShopItem();

        MagicItemRules.apply(line, "very rare", true, "  by a wizard ");

        assertThat(line.getRarity()).isEqualTo("VERY_RARE");
        assertThat(line.isRequiresAttunement()).isTrue();
        assertThat(line.getAttunementNote()).isEqualTo("by a wizard");
    }

    @Test
    void apply_leavesAMundaneLineUnset() {
        CuratedLootItem line = new CuratedLootItem();

        MagicItemRules.apply(line, " ", null, " ");

        assertThat(line.getRarity()).isNull();
        assertThat(line.isRequiresAttunement()).isFalse();
        assertThat(line.getAttunementNote()).isNull();
    }

    @Test
    void copy_carriesAllThree_fromACuratedLineToItsPoolCopy() {
        CuratedLootItem from = new CuratedLootItem();
        MagicItemRules.apply(from, "artifact", true, "by a cleric");
        SessionLootItem to = new SessionLootItem();

        MagicItemRules.copy(from, to);

        assertThat(to.getRarity()).isEqualTo("ARTIFACT");
        assertThat(to.isRequiresAttunement()).isTrue();
        assertThat(to.getAttunementNote()).isEqualTo("by a cleric");
    }

    // --- the inventory line ---

    @Test
    void stamp_writesAKeyOnlyWhenItHasAValue() {
        Map<String, Object> mundane = new LinkedHashMap<>();
        MagicItemRules.stamp(mundane, null, false, null);
        MagicItemRules.stamp(mundane, " ", false, "by a wizard"); // a note without the requirement says nothing
        assertThat(mundane).isEmpty();

        Map<String, Object> magic = new LinkedHashMap<>();
        MagicItemRules.stamp(magic, "RARE", true, " by a wizard ");
        assertThat(magic).containsExactly(
                Map.entry("rarity", "RARE"),
                Map.entry("requiresAttunement", true),
                Map.entry("attunementNote", "by a wizard"));

        Map<String, Object> noNote = new LinkedHashMap<>();
        MagicItemRules.stamp(noNote, "COMMON", true, " ");
        assertThat(noNote).containsOnlyKeys("rarity", "requiresAttunement");
    }
}
