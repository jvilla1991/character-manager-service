package com.moo.charactermanagerservice.dto;

/**
 * Add one loot line — exactly one of {@code catalogItemKey} (an SRD catalog
 * item) or {@code customName} (a free-hand item) must be set. Shared by the
 * curated-loot editor and the live session pool. The attribute fields apply to
 * custom lines only (a catalog line with any of them is rejected — the catalog
 * is authoritative there): {@code category} is the lowercase inventory label
 * (weapon|armor|material-component|gear|transport), {@code valueGp} the value in gold
 * (stored as copper), {@code weight} in pounds, {@code damage} for weapons and
 * {@code armorClass} for armor.
 *
 * <p>A custom line may also be a magic item: {@code rarity} (common, uncommon,
 * rare, very rare, legendary or artifact, in any letter case),
 * {@code requiresAttunement}, and {@code attunementNote} (who may attune, at
 * most 120 characters, only with {@code requiresAttunement}). They too are
 * rejected on a catalog line.
 */
public record AddLootItemRequest(
        String catalogItemKey,
        String customName,
        String customNotes,
        Integer qty,
        String category,
        Double valueGp,
        Double weight,
        String damage,
        String armorClass,
        Double bulk,
        String rarity,
        Boolean requiresAttunement,
        String attunementNote
) {
    /** A line that is no magic item. */
    public AddLootItemRequest(String catalogItemKey, String customName, String customNotes, Integer qty,
                              String category, Double valueGp, Double weight, String damage,
                              String armorClass, Double bulk) {
        this(catalogItemKey, customName, customNotes, qty, category, valueGp, weight, damage,
                armorClass, bulk, null, null, null);
    }
}
