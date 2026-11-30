package com.moo.charactermanagerservice.services;

import com.moo.charactermanagerservice.models.MagicItemFields;
import com.moo.charactermanagerservice.models.SrdItem;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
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

    /** {@link #attunementNote(boolean, String)} for a catalog item or a custom line. */
    static String attunementNote(MagicItemFields item) {
        return attunementNote(item.isRequiresAttunement(), item.getAttunementNote());
    }

    // --- custom items: what a DM may write -----------------------------------

    /** The longest note on who may attune. */
    static final int NOTE_MAX = 120;

    /**
     * A rarity as written by a person, in its stored form: any letter case, with
     * spaces or hyphens for the underscore ("very rare", "Very-Rare" and
     * "VERY_RARE" are one rarity). Blank means no rarity. 400 for anything else.
     */
    static String canonicalRarity(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String code = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s_-]+", "_");
        if (!RARITIES.contains(code)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "rarity must be one of common, uncommon, rare, very rare, legendary, artifact");
        }
        return code;
    }

    /**
     * 400 unless the magic-item fields of a line are sound. On a catalog line
     * they are refused outright, like the other attributes: the catalog decides
     * them. On a custom line the rarity must be a known one, and a note on who
     * may attune needs the item to require attunement and fits in
     * {@value #NOTE_MAX} characters. Sending {@code requiresAttunement: false}
     * claims nothing, so it is fine on any line.
     */
    static void validate(boolean catalogLine, String rarity, Boolean requiresAttunement, String attunementNote) {
        boolean requires = Boolean.TRUE.equals(requiresAttunement);
        boolean hasNote = attunementNote != null && !attunementNote.isBlank();
        boolean hasRarity = rarity != null && !rarity.isBlank();
        if (catalogLine) {
            if (hasRarity || requires || hasNote) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "rarity/requiresAttunement/attunementNote apply to custom items only "
                                + "— catalog items take theirs from the catalog");
            }
            return;
        }
        canonicalRarity(rarity);
        if (hasNote && !requires) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "attunementNote applies only to an item that requires attunement");
        }
        if (hasNote && attunementNote.trim().length() > NOTE_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "attunementNote must be " + NOTE_MAX + " characters or fewer");
        }
    }

    /**
     * Write validated magic-item fields onto a custom line (the rarity in its
     * stored form, a blank note as none). Call after {@link #validate}; a
     * catalog line simply keeps all three unset.
     */
    static void apply(MagicItemFields line, String rarity, Boolean requiresAttunement, String attunementNote) {
        boolean requires = Boolean.TRUE.equals(requiresAttunement);
        line.setRarity(canonicalRarity(rarity));
        line.setRequiresAttunement(requires);
        line.setAttunementNote(attunementNote(requires, attunementNote));
    }

    /** Copy one line's magic-item fields onto another (curated line to session pool copy). */
    static void copy(MagicItemFields from, MagicItemFields to) {
        to.setRarity(from.getRarity());
        to.setRequiresAttunement(from.isRequiresAttunement());
        to.setAttunementNote(from.getAttunementNote());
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
