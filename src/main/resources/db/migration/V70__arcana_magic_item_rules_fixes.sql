-- Rules check of the 65 Arcana Unleashed magic items seeded by V68, against
-- the book's chapter 5 (pp. 124-144). Every row was compared for name, item
-- type, rarity, attunement and its note, description, tier and price, and the
-- A-Z list was reconciled with the Magic Items table (pp. 124-125): all 47
-- items are there and nothing extra. Rarity, attunement, attunement notes and
-- prices all matched. The corrections below are the only differences found.
--
-- Rows are updated by item_key. Text fixes use replace() on details (TEXT
-- holding JSON), so re-running is a no-op once the old words are gone.
--
-- 1. Evolving items: the book names each tier with a word in front of the
--    item's name (an Uncommon Blossom Rod is a Budding Blossom Rod) and says
--    the name changes as the item evolves. V68 named the rows
--    "Blossom Rod (Uncommon)"; they now carry the book's names. The rarity
--    tag still shows beside every name. The notes now say which item and
--    tier a row is, and name the next tier for the DM's swap. The Necklace of
--    the Beastly Familiar gives no tier names, so it keeps "(Rarity)".
-- 2. Magic ammunition: the book's item type is "Weapon (Any Ammunition)", so
--    details.itemType is "Weapon", not "Ammunition". Category stays GEAR,
--    like the mundane arrows and bolts.
-- 3. Conjurer's Canopy: the Cube starts from the stick (a Cube's point of
--    origin is on one of its faces); V68 said it surrounds the stick.

-- --- 1. Evolving item names ---
UPDATE srd_item SET name = 'Budding Blossom Rod',
    details = replace(details, 'Evolving item; this tier is the Budding Blossom Rod.',
        'Evolving item: the Uncommon Blossom Rod (next: Flowering Blossom Rod).')
WHERE item_key = 'blossom-rod-uncommon';
UPDATE srd_item SET name = 'Flowering Blossom Rod',
    details = replace(details, 'Evolving item; this tier is the Flowering Blossom Rod.',
        'Evolving item: the Rare Blossom Rod (next: Somniferous Blossom Rod).')
WHERE item_key = 'blossom-rod-rare';
UPDATE srd_item SET name = 'Somniferous Blossom Rod',
    details = replace(details, 'Evolving item; this tier is the Somniferous Blossom Rod.',
        'Evolving item: the Very Rare Blossom Rod.')
WHERE item_key = 'blossom-rod-very-rare';

UPDATE srd_item SET name = 'Blemished Idol of Good Fortunes',
    details = replace(details, 'Evolving item; this tier is the Blemished Idol of Good Fortunes.',
        'Evolving item: the Uncommon Idol of Good Fortunes (next: Tarnished Idol of Good Fortunes).')
WHERE item_key = 'idol-of-good-fortunes-uncommon';
UPDATE srd_item SET name = 'Tarnished Idol of Good Fortunes',
    details = replace(details, 'Evolving item; this tier is the Tarnished Idol of Good Fortunes.',
        'Evolving item: the Rare Idol of Good Fortunes (next: Golden Idol of Good Fortunes).')
WHERE item_key = 'idol-of-good-fortunes-rare';
UPDATE srd_item SET name = 'Golden Idol of Good Fortunes',
    details = replace(details, 'Evolving item; this tier is the Golden Idol of Good Fortunes.',
        'Evolving item: the Very Rare Idol of Good Fortunes.')
WHERE item_key = 'idol-of-good-fortunes-very-rare';

UPDATE srd_item SET name = 'Three Keyholes Dagger',
    details = replace(details, 'Evolving item; this tier is the Three Keyholes Dagger.',
        'Evolving item: the Uncommon Keyholes Dagger (next: Ten Keyholes Dagger).')
WHERE item_key = 'keyholes-dagger-uncommon';
UPDATE srd_item SET name = 'Ten Keyholes Dagger',
    details = replace(details, 'Evolving item; this tier is the Ten Keyholes Dagger.',
        'Evolving item: the Rare Keyholes Dagger (next: Many Keyholes Dagger).')
WHERE item_key = 'keyholes-dagger-rare';
UPDATE srd_item SET name = 'Many Keyholes Dagger',
    details = replace(details, 'Evolving item; this tier is the Many Keyholes Dagger.',
        'Evolving item: the Very Rare Keyholes Dagger.')
WHERE item_key = 'keyholes-dagger-very-rare';

UPDATE srd_item SET name = 'Ominous Staff of Skulls',
    details = replace(details, 'Evolving item; this tier is the Ominous Staff of Skulls.',
        'Evolving item: the Uncommon Staff of Skulls (next: Chattering Staff of Skulls).')
WHERE item_key = 'staff-of-skulls-uncommon';
UPDATE srd_item SET name = 'Chattering Staff of Skulls',
    details = replace(details, 'Evolving item; this tier is the Chattering Staff of Skulls.',
        'Evolving item: the Rare Staff of Skulls (next: Pulverizing Staff of Skulls).')
WHERE item_key = 'staff-of-skulls-rare';
UPDATE srd_item SET name = 'Pulverizing Staff of Skulls',
    details = replace(details, 'Evolving item; this tier is the Pulverizing Staff of Skulls.',
        'Evolving item: the Very Rare Staff of Skulls.')
WHERE item_key = 'staff-of-skulls-very-rare';

UPDATE srd_item SET name = 'Barnacled Wave-Swept Weapon',
    details = replace(details, 'Evolving item; this tier is the Barnacled Wave-Swept Weapon.',
        'Evolving item: the Uncommon Wave-Swept Weapon (next: Aquatic Wave-Swept Weapon).')
WHERE item_key = 'wave-swept-weapon-uncommon';
UPDATE srd_item SET name = 'Aquatic Wave-Swept Weapon',
    details = replace(details, 'Evolving item; this tier is the Aquatic Wave-Swept Weapon.',
        'Evolving item: the Rare Wave-Swept Weapon (next: Ascendant Wave-Swept Weapon).')
WHERE item_key = 'wave-swept-weapon-rare';
UPDATE srd_item SET name = 'Ascendant Wave-Swept Weapon',
    details = replace(details, 'Evolving item; this tier is the Ascendant Wave-Swept Weapon.',
        'Evolving item: the Very Rare Wave-Swept Weapon.')
WHERE item_key = 'wave-swept-weapon-very-rare';

-- --- 2. Magic ammunition item type ---
UPDATE srd_item SET details = replace(details, '"itemType":"Ammunition"', '"itemType":"Weapon"')
WHERE item_key = 'dispelling-ammunition';
UPDATE srd_item SET details = replace(details, '"itemType":"Ammunition"', '"itemType":"Weapon"')
WHERE item_key = 'goading-ammunition';

-- --- 3. Conjurer's Canopy area ---
UPDATE srd_item SET details = replace(details,
        'it projects a 20 ft Cube of transparent force around itself.',
        'it projects a 20 ft Cube of transparent force with the stick as its point of origin, on one face of the Cube, not at its center.')
WHERE item_key = 'conjurers-canopy';
