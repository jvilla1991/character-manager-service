-- Rarity and attunement on the items a DM writes out by hand.
--
-- V67 gave the reference catalog (srd_item) a rarity, a "requires attunement"
-- flag and a note on who may attune. A custom line has no catalog row to take
-- them from, so the three line tables that can hold a custom item get the same
-- three columns:
--   * curated_loot_item  a prepped loot list's lines;
--   * session_loot_item  the lines of a loot pool in a live session
--                        (copied from a curated list, or added on the spot);
--   * shop_item          a curated shop's lines.
--
-- On a catalog line all three stay unset: the catalog is authoritative there.
-- Every existing row keeps rarity NULL and requires_attunement FALSE, so the
-- lines written before this migration read exactly as before.

ALTER TABLE curated_loot_item
    ADD COLUMN IF NOT EXISTS rarity              TEXT,
    ADD COLUMN IF NOT EXISTS requires_attunement BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS attunement_note     TEXT;

ALTER TABLE curated_loot_item
    ADD CONSTRAINT chk_curated_loot_item_rarity
    CHECK (rarity IS NULL OR rarity IN
        ('COMMON', 'UNCOMMON', 'RARE', 'VERY_RARE', 'LEGENDARY', 'ARTIFACT'));

ALTER TABLE session_loot_item
    ADD COLUMN IF NOT EXISTS rarity              TEXT,
    ADD COLUMN IF NOT EXISTS requires_attunement BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS attunement_note     TEXT;

ALTER TABLE session_loot_item
    ADD CONSTRAINT chk_session_loot_item_rarity
    CHECK (rarity IS NULL OR rarity IN
        ('COMMON', 'UNCOMMON', 'RARE', 'VERY_RARE', 'LEGENDARY', 'ARTIFACT'));

ALTER TABLE shop_item
    ADD COLUMN IF NOT EXISTS rarity              TEXT,
    ADD COLUMN IF NOT EXISTS requires_attunement BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS attunement_note     TEXT;

ALTER TABLE shop_item
    ADD CONSTRAINT chk_shop_item_rarity
    CHECK (rarity IS NULL OR rarity IN
        ('COMMON', 'UNCOMMON', 'RARE', 'VERY_RARE', 'LEGENDARY', 'ARTIFACT'));
