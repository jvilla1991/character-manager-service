package com.moo.charactermanagerservice.models;

/**
 * The three fields that make an item a magic item, wherever an item is stored:
 * a catalog row ({@link SrdItem}) and the lines that can hold a custom item
 * ({@link CuratedLootItem}, {@link SessionLootItem}, {@link ShopItem}).
 */
public interface MagicItemFields {

    String getRarity();              // COMMON | UNCOMMON | RARE | VERY_RARE | LEGENDARY | ARTIFACT; null = mundane
    boolean isRequiresAttunement();  // works only while a character is attuned to it
    String getAttunementNote();      // who may attune, e.g. "by a wizard"; shown, never enforced

    void setRarity(String rarity);
    void setRequiresAttunement(boolean requiresAttunement);
    void setAttunementNote(String attunementNote);
}
