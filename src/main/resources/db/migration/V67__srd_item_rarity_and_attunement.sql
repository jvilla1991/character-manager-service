-- Magic items in the reference catalog.
--
-- A catalog row may now carry a rarity and say whether it must be attuned:
--   * rarity              NULL for a mundane item (every row seeded so far), else
--                         one of the six values below;
--   * requires_attunement the item works only while a character is attuned to it;
--   * attunement_note     who may attune, when the item restricts it
--                         (e.g. 'by a wizard'); shown, never enforced.
--
-- Every existing row keeps rarity NULL and requires_attunement FALSE, so the
-- mundane catalog reads exactly as before. The effects of a magic item stay
-- text in `details`; nothing here changes a character's numbers.

ALTER TABLE srd_item
    ADD COLUMN IF NOT EXISTS rarity              TEXT,
    ADD COLUMN IF NOT EXISTS requires_attunement BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS attunement_note     TEXT;

ALTER TABLE srd_item
    ADD CONSTRAINT chk_srd_item_rarity
    CHECK (rarity IS NULL OR rarity IN
        ('COMMON', 'UNCOMMON', 'RARE', 'VERY_RARE', 'LEGENDARY', 'ARTIFACT'));
