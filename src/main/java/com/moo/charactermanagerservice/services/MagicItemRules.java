package com.moo.charactermanagerservice.services;

import com.moo.charactermanagerservice.models.SrdItem;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What makes an item a magic item: a rarity, and whether it must be attuned.
 * A mundane item has no rarity. An item's effects stay text (its description);
 * nothing here changes a character's Armor Class, attacks or saves.
 */
final class MagicItemRules {

    /** The rarities an item may carry, lowest first. No rarity means a mundane item. */
    static final List<String> RARITIES =
            List.of("COMMON", "UNCOMMON", "RARE", "VERY_RARE", "LEGENDARY", "ARTIFACT");

    static final String ARTIFACT = "ARTIFACT";

    /**
     * The inventory-line keys this feature owns. A catalog item's details can
     * never set one of them: the rarity and attunement come from the item's
     * own columns, and "attuned" only from the attunement rules.
     */
    static final Set<String> LINE_KEYS = Set.of("rarity", "requiresAttunement", "attunementNote", "attuned");

    private MagicItemRules() {}

    /** An artifact has no price: it is never sold, only found as loot or granted by the DM. */
    static boolean isArtifact(String rarity) {
        return ARTIFACT.equals(rarity);
    }

    /** True for a catalog item with a rarity; a standard shop sells mundane items only. */
    static boolean isMagic(SrdItem item) {
        return item.getRarity() != null;
    }

    /**
     * Who may attune to the item, or null: a note says something only on an
     * item that requires attunement, and a blank one says nothing.
     */
    static String attunementNote(boolean requiresAttunement, String note) {
        return requiresAttunement && note != null && !note.isBlank() ? note.trim() : null;
    }

    /** {@link #attunementNote(boolean, String)} for a catalog item. */
    static String attunementNote(SrdItem item) {
        return attunementNote(item.isRequiresAttunement(), item.getAttunementNote());
    }

    /**
     * Write the magic-item fields onto an inventory line. A key is written only
     * when it has a value, so a mundane item's line gains nothing.
     */
    static void stamp(Map<String, Object> entry, String rarity, boolean requiresAttunement, String note) {
        if (rarity != null && !rarity.isBlank()) entry.put("rarity", rarity);
        if (requiresAttunement) entry.put("requiresAttunement", true);
        String shown = attunementNote(requiresAttunement, note);
        if (shown != null) entry.put("attunementNote", shown);
    }
}
