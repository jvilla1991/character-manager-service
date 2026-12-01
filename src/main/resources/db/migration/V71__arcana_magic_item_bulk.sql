-- Darker Dungeons bulk for the Arcana Unleashed magic items (V68).
--
-- V68 had no bulk ratings to copy, so it stamped every row from the weight
-- bands (unknown weight -> 1). This pass rates all 65 rows the way V39/V40
-- rated the mundane catalog (Darker Dungeons ch. 10):
--
--   1. A magic version of a mundane item takes that item's official DD
--      rating: a staff or quarterstaff 3 (Quarterstaff / Arcane Focus Staff,
--      L), a dagger or sickle 1, a wand / rod / orb / book / potion 1, a
--      ring 0.2 (Signet Ring), one piece of ammunition 0.2 (Dart).
--   2. Anything else is sized by the book's description on the p. 56 scale:
--      Tiny 0.2 smaller than a palm; Small 1 up to a handspan; Medium 2 up
--      to an arm's length; Large 3 longer than an arm; X-Large 6.
--
-- 47 rows already had the right value. The 18 rows below change:
--   - the staffs and the Martialist's Quarterstaff were banded from 4 lb to
--     2; the mundane quarterstaff they copy is 3;
--   - long objects (walking stick, broom) are Large;
--   - the Universal Pantograph is a 2 ft oak box, as big as a Chest (6);
--   - the Wave-Swept Weapon row covers five swords: it takes the bulkiest,
--     Greatsword / Longsword 3 (Rapier / Scimitar / Shortsword are 2);
--   - Tramontane Armor covers light and medium armor: it takes the bulkiest,
--     medium 6 (light armor is 3);
--   - a hand bellows, a ventriloquist's doll and a rolled tapestry are
--     Medium (2, like a bedroll); one dose of fertilizer powder is Tiny (0.2,
--     like a vial).
--
-- Weight is left as V68 set it. Idempotent: re-running sets the same values.
UPDATE srd_item AS s SET bulk = v.bulk
FROM (VALUES
  -- staffs: the mundane quarterstaff (V22) is 3
  ('martialists-quarterstaff',    3.0),
  ('dissuader',                   3.0),
  ('staff-of-the-lost',           3.0),
  ('diamond-staff',               3.0),
  ('staff-of-skulls-uncommon',    3.0),
  ('staff-of-skulls-rare',        3.0),
  ('staff-of-skulls-very-rare',   3.0),
  -- several base items: the bulkiest one
  ('wave-swept-weapon-uncommon',  3.0),
  ('wave-swept-weapon-rare',      3.0),
  ('wave-swept-weapon-very-rare', 3.0),
  ('tramontane-armor',            6.0),
  -- sized from the book's description
  ('conjurers-canopy',            3.0),
  ('sweeping-broom',              3.0),
  ('universal-pantograph',        6.0),
  ('bellows-of-strangulation',    2.0),
  ('spell-slingers-puppet',       2.0),
  ('dream-weaver',                2.0),
  ('evergreen-fertilizer',        0.2)
) AS v(item_key, bulk)
WHERE s.item_key = v.item_key;
