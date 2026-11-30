package com.moo.charactermanagerservice.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moo.charactermanagerservice.dto.AddShopItemRequest;
import com.moo.charactermanagerservice.dto.CuratedShopItemView;
import com.moo.charactermanagerservice.dto.CuratedShopView;
import com.moo.charactermanagerservice.dto.ImportShopRequest;
import com.moo.charactermanagerservice.dto.ShopSummaryView;
import com.moo.charactermanagerservice.models.Campaign;
import com.moo.charactermanagerservice.models.Shop;
import com.moo.charactermanagerservice.models.ShopItem;
import com.moo.charactermanagerservice.models.SrdItem;
import com.moo.charactermanagerservice.repositories.ShopItemRepository;
import com.moo.charactermanagerservice.repositories.ShopRepository;
import com.moo.charactermanagerservice.repositories.SrdItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CuratedShopServiceTest {

    @Mock private ShopRepository shopRepository;
    @Mock private ShopItemRepository shopItemRepository;
    @Mock private SrdItemRepository srdItemRepository;
    @Mock private CampaignService campaignService;

    private CuratedShopService service;

    private UUID dmId;
    private UUID strangerId;
    private Shop shop;

    @BeforeEach
    void setUp() {
        service = new CuratedShopService(shopRepository, shopItemRepository, srdItemRepository,
                campaignService, new ObjectMapper());
        dmId = UUID.randomUUID();
        strangerId = UUID.randomUUID();

        shop = new Shop();
        shop.setId(5L);
        shop.setCampaignId(1L);
        shop.setDmUserId(dmId);
        shop.setName("Smithy");
    }

    // --- createShop ---

    @Test
    void createShop_assertsCampaignDm_andPersists() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());
        when(shopRepository.save(any(Shop.class))).thenAnswer(inv -> {
            Shop s = inv.getArgument(0);
            s.setId(5L);
            return s;
        });
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of());

        CuratedShopView view = service.createShop(1L, "Smithy", "Phandalin", dmId);

        assertThat(view.name()).isEqualTo("Smithy");
        assertThat(view.items()).isEmpty();
        verify(shopRepository).save(any(Shop.class));
    }

    @Test
    void createShop_throws400_whenNameBlank() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());
        assertThatThrownBy(() -> service.createShop(1L, "  ", null, dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
    }

    @Test
    void createShop_propagates403_whenNotCampaignDm() {
        when(campaignService.findByIdForDm(1L, strangerId))
                .thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Access denied"));
        assertThatThrownBy(() -> service.createShop(1L, "Smithy", null, strangerId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(403));
    }

    // --- custom (non-catalog) lines ---

    private static AddShopItemRequest customItem(String name, Long priceCp, String category,
                                                 Double weight, Double bulk, String damage,
                                                 String armorClass, String notes) {
        return new AddShopItemRequest(null, priceCp, name, notes, category, weight, bulk, damage, armorClass);
    }

    private static ShopItem customLine(Long id, String name, Long priceCp) {
        ShopItem i = new ShopItem();
        i.setId(id);
        i.setShopId(5L);
        i.setCustomName(name);
        i.setPriceCp(priceCp);
        return i;
    }

    @Test
    void addItem_custom_savesTheDmsOwnStats_withoutTouchingTheCatalog() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of());

        service.addItem(5L, customItem("  Flametongue ", 500000L, "weapon", 3.0, 2.0,
                " 1d8 slashing + 2d6 fire ", null, " Requires attunement. Ignites on command. "), dmId);

        ArgumentCaptor<ShopItem> captor = ArgumentCaptor.forClass(ShopItem.class);
        verify(shopItemRepository).save(captor.capture());
        ShopItem saved = captor.getValue();
        assertThat(saved.isCustom()).isTrue();
        assertThat(saved.getCatalogItemKey()).isNull();
        assertThat(saved.getCustomName()).isEqualTo("Flametongue");
        assertThat(saved.getPriceCp()).isEqualTo(500000L);
        assertThat(saved.getCategory()).isEqualTo("weapon");
        assertThat(saved.getWeight()).isEqualByComparingTo("3");
        assertThat(saved.getBulk()).isEqualByComparingTo("2");
        assertThat(saved.getDamage()).isEqualTo("1d8 slashing + 2d6 fire");
        assertThat(saved.getCustomNotes()).isEqualTo("Requires attunement. Ignites on command.");
        verifyNoInteractions(srdItemRepository);
    }

    @Test
    void addItem_custom_isFree_whenNoPriceGiven() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of());

        service.addItem(5L, customItem("Lucky Coin", null, null, null, null, null, null, null), dmId);

        ArgumentCaptor<ShopItem> captor = ArgumentCaptor.forClass(ShopItem.class);
        verify(shopItemRepository).save(captor.capture());
        assertThat(captor.getValue().getPriceCp()).isZero();
    }

    @Test
    void addItem_throws400_whenNeitherOrBothKeyAndName() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));

        assertThatThrownBy(() -> service.addItem(5L,
                new AddShopItemRequest(null, null, " ", null, null, null, null, null, null), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        assertThatThrownBy(() -> service.addItem(5L,
                new AddShopItemRequest("longsword", null, "Longsword", null, null, null, null, null, null), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        verify(shopItemRepository, never()).save(any());
    }

    @Test
    void addItem_throws400_whenStatsAreIncoherent() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));

        // a catalog line takes its stats from the catalog
        assertThatThrownBy(() -> service.addItem(5L,
                new AddShopItemRequest("longsword", null, null, null, "weapon", null, null, "2d6", null), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        // damage belongs to weapons, a category must be a known one, a price cannot be negative
        assertThatThrownBy(() -> service.addItem(5L,
                customItem("Odd Rock", 100L, "gear", null, null, "1d4", null, null), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        assertThatThrownBy(() -> service.addItem(5L,
                customItem("Odd Rock", 100L, "artifact", null, null, null, null, null), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        assertThatThrownBy(() -> service.addItem(5L,
                customItem("Odd Rock", -1L, null, null, null, null, null, null), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        verify(shopItemRepository, never()).save(any());
    }

    @Test
    void getShop_describesACustomLineLikeACatalogOne() {
        ShopItem custom = customLine(11L, "Mithral Shirt", 80000L);
        custom.setCategory("armor");
        custom.setArmorClass("13 + Dex modifier (max 2)");
        custom.setWeight(new java.math.BigDecimal("10"));
        custom.setBulk(new java.math.BigDecimal("2"));
        custom.setCustomNotes("No Stealth disadvantage.");
        ShopItem catalog = new ShopItem();
        catalog.setId(12L);
        catalog.setShopId(5L);
        catalog.setCatalogItemKey("longsword");
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of(custom, catalog));
        when(srdItemRepository.findByItemKeyIn(List.of("longsword")))
                .thenReturn(List.of(srd("longsword", "Longsword", 1500)));

        CuratedShopView view = service.getShop(5L, dmId);

        assertThat(view.items()).extracting(CuratedShopItemView::name)
                .containsExactly("Longsword", "Mithral Shirt");
        CuratedShopItemView shirt = view.items().get(1);
        assertThat(shirt.custom()).isTrue();
        assertThat(shirt.catalogItemKey()).isNull();
        assertThat(shirt.category()).isEqualTo("ARMOR");
        assertThat(shirt.priceOverrideCp()).isEqualTo(80000L);
        assertThat(shirt.effectiveCostCp()).isEqualTo(80000L);
        assertThat(shirt.bulk()).isEqualByComparingTo("2");
        assertThat(shirt.notes()).isEqualTo("No Stealth disadvantage.");
        assertThat(shirt.details())
                .containsEntry("armorClass", "13 + Dex modifier (max 2)")
                .containsEntry("notes", "No Stealth disadvantage.");
        assertThat(view.items().get(0).custom()).isFalse();
    }

    @Test
    void updateItem_throws400_whenClearingACustomLinesPrice() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(shopItemRepository.findById(11L)).thenReturn(Optional.of(customLine(11L, "Lucky Coin", 100L)));

        assertThatThrownBy(() -> service.updateItem(5L, 11L, null, dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        verify(shopItemRepository, never()).save(any());
    }

    @Test
    void importShop_mixesCatalogAndCustomLines_andAllowsRepeatedCustomNames() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());
        when(shopRepository.save(any(Shop.class))).thenAnswer(inv -> {
            Shop s = inv.getArgument(0);
            s.setId(9L);
            return s;
        });
        when(srdItemRepository.findByItemKeyIn(List.of("longsword")))
                .thenReturn(List.of(srd("longsword", "Longsword", 1500)));

        service.importShop(1L, new ImportShopRequest("Curios", null, List.of(
                new ImportShopRequest.Item("longsword", 12.0),
                new ImportShopRequest.Item(null, 450.0, "Cloak of Protection", "Requires attunement. +1 AC.",
                        "gear", 1.0, 1.0, null, null),
                new ImportShopRequest.Item(null, 0.5, "Healing Draught", null, null, null, null, null, null),
                new ImportShopRequest.Item(null, 0.75, "Healing Draught", null, null, null, null, null, null))),
                dmId);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ShopItem>> captor = ArgumentCaptor.forClass(List.class);
        verify(shopItemRepository).saveAll(captor.capture());
        List<ShopItem> saved = captor.getValue();
        assertThat(saved).hasSize(4);
        assertThat(saved.get(0).getCatalogItemKey()).isEqualTo("longsword");
        assertThat(saved.get(0).getPriceCp()).isEqualTo(1200L);
        assertThat(saved.get(1).isCustom()).isTrue();
        assertThat(saved.get(1).getCustomName()).isEqualTo("Cloak of Protection");
        assertThat(saved.get(1).getPriceCp()).isEqualTo(45000L);
        assertThat(saved.get(1).getCustomNotes()).isEqualTo("Requires attunement. +1 AC.");
        assertThat(saved.get(1).getBulk()).isEqualByComparingTo("1");
        assertThat(saved.get(2).getPriceCp()).isEqualTo(50L);
        assertThat(saved.get(3).getPriceCp()).isEqualTo(75L);
    }

    @Test
    void importShop_throws400_andWritesNothing_whenACustomLineIsWrong() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());

        // no price: a custom item has no catalog price to fall back on
        assertThatThrownBy(() -> service.importShop(1L, new ImportShopRequest("Curios", null, List.of(
                new ImportShopRequest.Item(null, null, "Lucky Coin", null, null, null, null, null, null))), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400))
                .hasMessageContaining("Lucky Coin");
        // both a key and a name
        assertThatThrownBy(() -> service.importShop(1L, new ImportShopRequest("Curios", null, List.of(
                new ImportShopRequest.Item("longsword", 1.0, "Longsword", null, null, null, null, null, null))), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        // an armor class on something that is not armor
        assertThatThrownBy(() -> service.importShop(1L, new ImportShopRequest("Curios", null, List.of(
                new ImportShopRequest.Item(null, 1.0, "Odd Rock", null, "gear", null, null, null, "14"))), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        verify(shopRepository, never()).save(any());
        verify(shopItemRepository, never()).saveAll(any());
    }

    // --- importShop (pasted JSON) ---

    @Test
    void importShop_createsShopAndLines_withGoldOverridesConvertedToCopper() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());
        when(shopRepository.save(any(Shop.class))).thenAnswer(inv -> {
            Shop s = inv.getArgument(0);
            s.setId(9L);
            return s;
        });
        when(srdItemRepository.findByItemKeyIn(List.of("longsword", "rations")))
                .thenReturn(List.of(srd("longsword", "Longsword", 1500), srd("rations", "Rations", 50)));

        service.importShop(1L, new ImportShopRequest("The Gilded Flask", "Phandalin", List.of(
                new ImportShopRequest.Item("longsword", 12.0),
                new ImportShopRequest.Item("rations", null))), dmId);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ShopItem>> captor = ArgumentCaptor.forClass(List.class);
        verify(shopItemRepository).saveAll(captor.capture());
        List<ShopItem> lines = captor.getValue();
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).getCatalogItemKey()).isEqualTo("longsword");
        assertThat(lines.get(0).getPriceCp()).isEqualTo(1200L); // 12 gp override
        assertThat(lines.get(1).getPriceCp()).isNull();          // inherit catalog price
    }

    @Test
    void importShop_throws400_listingEveryUnknownKey_andWritesNothing() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());
        when(srdItemRepository.findByItemKeyIn(List.of("longsword", "vorpal-blade", "hand-grenade")))
                .thenReturn(List.of(srd("longsword", "Longsword", 1500)));

        assertThatThrownBy(() -> service.importShop(1L, new ImportShopRequest("Bad Shop", null, List.of(
                new ImportShopRequest.Item("longsword", null),
                new ImportShopRequest.Item("vorpal-blade", null),
                new ImportShopRequest.Item("hand-grenade", null))), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    assertThat(status(e)).isEqualTo(400);
                    assertThat(e.getMessage()).contains("vorpal-blade").contains("hand-grenade");
                });
        verify(shopRepository, never()).save(any());
        verify(shopItemRepository, never()).saveAll(any());
    }

    @Test
    void importShop_throws400_onBlankNameOrDuplicateKeys() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());

        assertThatThrownBy(() -> service.importShop(1L,
                new ImportShopRequest(" ", null, List.of()), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));

        assertThatThrownBy(() -> service.importShop(1L, new ImportShopRequest("Dupes", null, List.of(
                new ImportShopRequest.Item("longsword", null),
                new ImportShopRequest.Item("longsword", 5.0))), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        verify(shopRepository, never()).save(any());
    }

    @Test
    void importCategory_acceptsGear() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of());
        when(srdItemRepository.findByCategoryOrderByNameAsc("GEAR")).thenReturn(List.of());

        service.importCategory(5L, "GEAR", dmId); // used to 400 — the picker offers Gear

        verify(srdItemRepository).findByCategoryOrderByNameAsc("GEAR");
    }

    // --- listShops ---

    @Test
    void listShops_returnsSummariesWithItemCount() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());
        when(shopRepository.findByCampaignIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(shop));
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of(shopItem(1L, "longsword", null)));

        List<ShopSummaryView> views = service.listShops(1L, dmId);

        assertThat(views).hasSize(1);
        assertThat(views.get(0).itemCount()).isEqualTo(1);
    }

    // --- getShop / ownership ---

    @Test
    void getShop_resolvesEffectivePrice_overrideElseCatalog() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of(
                shopItem(1L, "longsword", null),     // inherit catalog (1500)
                shopItem(2L, "dagger", 50L)));        // override to 50
        when(srdItemRepository.findByItemKeyIn(any())).thenReturn(List.of(
                srd("longsword", "Longsword", 1500), srd("dagger", "Dagger", 200)));

        CuratedShopView view = service.getShop(5L, dmId);

        assertThat(view.items()).hasSize(2);
        assertThat(view.items()).anySatisfy(i -> {
            if (i.catalogItemKey().equals("longsword")) {
                assertThat(i.priceOverrideCp()).isNull();
                assertThat(i.effectiveCostCp()).isEqualTo(1500);
            }
        });
        assertThat(view.items()).anySatisfy(i -> {
            if (i.catalogItemKey().equals("dagger")) {
                assertThat(i.priceOverrideCp()).isEqualTo(50);
                assertThat(i.effectiveCostCp()).isEqualTo(50);
            }
        });
    }

    @Test
    void getShop_throws403_whenNotOwner() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        assertThatThrownBy(() -> service.getShop(5L, strangerId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(403));
    }

    @Test
    void getShop_throws404_whenMissing() {
        when(shopRepository.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getShop(9L, dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(404));
    }

    // --- addItem ---

    @Test
    void addItem_validatesCatalog_dedupes_andSaves() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(srdItemRepository.findByItemKey("longsword")).thenReturn(Optional.of(srd("longsword", "Longsword", 1500)));
        when(shopItemRepository.findByShopIdAndCatalogItemKey(5L, "longsword")).thenReturn(Optional.empty());
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of(shopItem(1L, "longsword", null)));
        when(srdItemRepository.findByItemKeyIn(any())).thenReturn(List.of(srd("longsword", "Longsword", 1500)));

        service.addItem(5L, "longsword", null, dmId);

        verify(shopItemRepository).save(any(ShopItem.class));
    }

    @Test
    void addItem_throws404_whenCatalogItemUnknown() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(srdItemRepository.findByItemKey("frostbrand")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.addItem(5L, "frostbrand", null, dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(404));
        verify(shopItemRepository, never()).save(any());
    }

    @Test
    void addItem_throws409_whenAlreadyInShop() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(srdItemRepository.findByItemKey("longsword")).thenReturn(Optional.of(srd("longsword", "Longsword", 1500)));
        when(shopItemRepository.findByShopIdAndCatalogItemKey(5L, "longsword"))
                .thenReturn(Optional.of(shopItem(1L, "longsword", null)));
        assertThatThrownBy(() -> service.addItem(5L, "longsword", null, dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(409));
        verify(shopItemRepository, never()).save(any());
    }

    @Test
    void addItem_throws400_whenPriceNegative() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(srdItemRepository.findByItemKey("longsword")).thenReturn(Optional.of(srd("longsword", "Longsword", 1500)));
        when(shopItemRepository.findByShopIdAndCatalogItemKey(5L, "longsword")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.addItem(5L, "longsword", -10L, dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
    }

    // --- importCategory ---

    @Test
    @SuppressWarnings("unchecked")
    void importCategory_addsMissingCatalogItems_skippingExisting() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of(shopItem(1L, "longsword", null)));
        when(srdItemRepository.findByCategoryOrderByNameAsc("WEAPON")).thenReturn(List.of(
                srd("longsword", "Longsword", 1500), srd("dagger", "Dagger", 200)));
        when(srdItemRepository.findByItemKeyIn(any())).thenReturn(List.of(srd("longsword", "Longsword", 1500)));

        service.importCategory(5L, "weapon", dmId);

        ArgumentCaptor<List<ShopItem>> captor = ArgumentCaptor.forClass(List.class);
        verify(shopItemRepository).saveAll(captor.capture());
        List<ShopItem> added = captor.getValue();
        assertThat(added).hasSize(1); // longsword already present, only dagger added
        assertThat(added.get(0).getCatalogItemKey()).isEqualTo("dagger");
        assertThat(added.get(0).getPriceCp()).isNull(); // inherits catalog price
    }

    @Test
    void importCategory_throws400_forUnsupportedCategory() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        assertThatThrownBy(() -> service.importCategory(5L, "potions", dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
    }

    // --- removeItem ---

    @Test
    void removeItem_throws404_whenItemNotInThisShop() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        ShopItem other = shopItem(7L, "dagger", null);
        other.setShopId(99L); // belongs to a different shop
        when(shopItemRepository.findById(7L)).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> service.removeItem(5L, 7L, dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(404));
    }

    // --- magic items: rarity and attunement ---

    private static SrdItem magic(String key, String name, String rarity, long costCp) {
        SrdItem s = srd(key, name, costCp);
        s.setRarity(rarity);
        s.setRequiresAttunement(true);
        s.setAttunementNote("by a paladin");
        return s;
    }

    @Test
    void addItem_throws400_forAnArtifact_andSavesNothing() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(srdItemRepository.findByItemKey("au-world-splitter"))
                .thenReturn(Optional.of(magic("au-world-splitter", "World Splitter", "ARTIFACT", 0)));

        assertThatThrownBy(() -> service.addItem(5L, "au-world-splitter", 100L, dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    assertThat(status(e)).isEqualTo(400);
                    assertThat(((ResponseStatusException) e).getReason())
                            .isEqualTo("Artifacts have no price and cannot be sold in a shop");
                });
        verify(shopItemRepository, never()).save(any());
    }

    @Test
    void addItem_takesAMagicItemBelowArtifact_andTheViewCarriesItsRarityAndAttunement() {
        SrdItem sunBlade = magic("au-sun-blade", "Sun Blade", "RARE", 500000);
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(srdItemRepository.findByItemKey("au-sun-blade")).thenReturn(Optional.of(sunBlade));
        when(shopItemRepository.findByShopIdAndCatalogItemKey(5L, "au-sun-blade")).thenReturn(Optional.empty());
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of(
                shopItem(1L, "longsword", null), shopItem(2L, "au-sun-blade", null),
                customLine(3L, "Healing Draught", 5000L)));
        when(srdItemRepository.findByItemKeyIn(any()))
                .thenReturn(List.of(srd("longsword", "Longsword", 1500), sunBlade));

        CuratedShopView view = service.addItem(5L, "au-sun-blade", null, dmId);

        verify(shopItemRepository).save(any(ShopItem.class));
        assertThat(view.items()).extracting(CuratedShopItemView::name)
                .containsExactly("Healing Draught", "Longsword", "Sun Blade");
        CuratedShopItemView custom = view.items().get(0);
        assertThat(custom.rarity()).isNull();
        assertThat(custom.requiresAttunement()).isFalse();
        assertThat(custom.attunementNote()).isNull();
        CuratedShopItemView mundane = view.items().get(1);
        assertThat(mundane.rarity()).isNull();
        assertThat(mundane.requiresAttunement()).isFalse();
        assertThat(mundane.attunementNote()).isNull();
        CuratedShopItemView rare = view.items().get(2);
        assertThat(rare.rarity()).isEqualTo("RARE");
        assertThat(rare.requiresAttunement()).isTrue();
        assertThat(rare.attunementNote()).isEqualTo("by a paladin");
    }

    @Test
    void importShop_throws400_namingEveryArtifact_andWritesNothing() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());
        when(srdItemRepository.findByItemKeyIn(List.of("longsword", "au-world-splitter", "au-sun-blade")))
                .thenReturn(List.of(srd("longsword", "Longsword", 1500),
                        magic("au-world-splitter", "World Splitter", "ARTIFACT", 0),
                        magic("au-sun-blade", "Sun Blade", "RARE", 500000)));

        assertThatThrownBy(() -> service.importShop(1L, new ImportShopRequest("Relics", null, List.of(
                new ImportShopRequest.Item("longsword", null),
                new ImportShopRequest.Item("au-world-splitter", 10.0),
                new ImportShopRequest.Item("au-sun-blade", null))), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    assertThat(status(e)).isEqualTo(400);
                    assertThat(((ResponseStatusException) e).getReason()).isEqualTo(
                            "Artifacts have no price and cannot be sold in a shop: au-world-splitter");
                });
        verify(shopRepository, never()).save(any());
        verify(shopItemRepository, never()).saveAll(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void importCategory_bringsInOnlyTheMundaneItems() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of());
        when(srdItemRepository.findByCategoryOrderByNameAsc("WEAPON")).thenReturn(List.of(
                srd("dagger", "Dagger", 200), magic("au-sun-blade", "Sun Blade", "RARE", 500000),
                magic("au-world-splitter", "World Splitter", "ARTIFACT", 0)));

        service.importCategory(5L, "weapon", dmId);

        ArgumentCaptor<List<ShopItem>> captor = ArgumentCaptor.forClass(List.class);
        verify(shopItemRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).extracting(ShopItem::getCatalogItemKey).containsExactly("dagger");
    }

    // --- custom magic items ---

    private static AddShopItemRequest customMagic(String name, String rarity, Boolean requiresAttunement,
                                                  String attunementNote) {
        return new AddShopItemRequest(null, 5000L, name, null, "gear", null, null, null, null,
                rarity, requiresAttunement, attunementNote);
    }

    @Test
    void addItem_custom_storesRarityAndAttunement_andTheViewCarriesThem() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        ShopItem stored = customLine(3L, "Cloak of Stars", 5000L);
        stored.setRarity("VERY_RARE");
        stored.setRequiresAttunement(true);
        stored.setAttunementNote("by a spellcaster");
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of(stored, customLine(4L, "Healing Draught", 50L)));

        CuratedShopView view = service.addItem(5L,
                customMagic("Cloak of Stars", " very rare ", true, "  by a spellcaster "), dmId);

        ArgumentCaptor<ShopItem> captor = ArgumentCaptor.forClass(ShopItem.class);
        verify(shopItemRepository).save(captor.capture());
        ShopItem saved = captor.getValue();
        assertThat(saved.getRarity()).isEqualTo("VERY_RARE"); // stored in its one canonical form
        assertThat(saved.isRequiresAttunement()).isTrue();
        assertThat(saved.getAttunementNote()).isEqualTo("by a spellcaster");

        CuratedShopItemView magic = view.items().get(0);
        assertThat(magic.name()).isEqualTo("Cloak of Stars");
        assertThat(magic.rarity()).isEqualTo("VERY_RARE");
        assertThat(magic.requiresAttunement()).isTrue();
        assertThat(magic.attunementNote()).isEqualTo("by a spellcaster");
        CuratedShopItemView mundane = view.items().get(1);
        assertThat(mundane.rarity()).isNull();
        assertThat(mundane.requiresAttunement()).isFalse();
        assertThat(mundane.attunementNote()).isNull();
        verifyNoInteractions(srdItemRepository);
    }

    @Test
    void addItem_custom_withoutTheFields_staysAMundaneLine() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of());

        service.addItem(5L, customItem("Healing Draught", 50L, null, null, null, null, null, null), dmId);

        ArgumentCaptor<ShopItem> captor = ArgumentCaptor.forClass(ShopItem.class);
        verify(shopItemRepository).save(captor.capture());
        assertThat(captor.getValue().getRarity()).isNull();
        assertThat(captor.getValue().isRequiresAttunement()).isFalse();
        assertThat(captor.getValue().getAttunementNote()).isNull();
    }

    @Test
    void addItem_throws400_whenTheMagicFieldsAreWrong_andSavesNothing() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));

        // a rarity nobody knows
        assertThatThrownBy(() -> service.addItem(5L, customMagic("Charm", "mythic", null, null), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        // a note on an item that needs no attunement
        assertThatThrownBy(() -> service.addItem(5L, customMagic("Charm", "rare", false, "by a wizard"), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        // a note that is too long
        assertThatThrownBy(() -> service.addItem(5L, customMagic("Charm", "rare", true, "x".repeat(121)), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        // any of the three on a catalog line
        assertThatThrownBy(() -> service.addItem(5L, new AddShopItemRequest("longsword", null, null, null,
                null, null, null, null, null, "rare", null, null), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        assertThatThrownBy(() -> service.addItem(5L, new AddShopItemRequest("longsword", null, null, null,
                null, null, null, null, null, null, true, null), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        verify(shopItemRepository, never()).save(any());
        verifyNoInteractions(srdItemRepository);
    }

    @Test
    void addItem_throws400_forACustomArtifact_likeACatalogOne() {
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));

        assertThatThrownBy(() -> service.addItem(5L, customMagic("Crown of Ages", "Artifact", true, null), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    assertThat(status(e)).isEqualTo(400);
                    assertThat(((ResponseStatusException) e).getReason())
                            .isEqualTo("Artifacts have no price and cannot be sold in a shop");
                });
        verify(shopItemRepository, never()).save(any());
    }

    @Test
    void addItem_catalogLine_mayStillSayItNeedsNoAttunement() {
        // a client that always sends the flag claims nothing with "false"
        when(shopRepository.findById(5L)).thenReturn(Optional.of(shop));
        when(srdItemRepository.findByItemKey("longsword")).thenReturn(Optional.of(srd("longsword", "Longsword", 1500)));
        when(shopItemRepository.findByShopIdAndCatalogItemKey(5L, "longsword")).thenReturn(Optional.empty());
        when(shopItemRepository.findByShopId(5L)).thenReturn(List.of());

        service.addItem(5L, new AddShopItemRequest("longsword", null, null, null,
                null, null, null, null, null, " ", false, ""), dmId);

        ArgumentCaptor<ShopItem> captor = ArgumentCaptor.forClass(ShopItem.class);
        verify(shopItemRepository).save(captor.capture());
        assertThat(captor.getValue().getCatalogItemKey()).isEqualTo("longsword");
        assertThat(captor.getValue().getRarity()).isNull();
        assertThat(captor.getValue().isRequiresAttunement()).isFalse();
    }

    @Test
    void importShop_storesACustomLinesRarityAndAttunement() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());
        when(shopRepository.save(any(Shop.class))).thenAnswer(inv -> {
            Shop s = inv.getArgument(0);
            s.setId(9L);
            return s;
        });
        when(srdItemRepository.findByItemKeyIn(List.of("longsword")))
                .thenReturn(List.of(srd("longsword", "Longsword", 1500)));

        service.importShop(1L, new ImportShopRequest("Curios", null, List.of(
                new ImportShopRequest.Item("longsword", 12.0),
                new ImportShopRequest.Item(null, 5000.0, "Sun Blade", null, "weapon", null, null,
                        "1d8 radiant", null, "Rare", true, "by a paladin"),
                new ImportShopRequest.Item(null, 0.5, "Healing Draught", null, null, null, null, null, null))),
                dmId);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ShopItem>> captor = ArgumentCaptor.forClass(List.class);
        verify(shopItemRepository).saveAll(captor.capture());
        List<ShopItem> saved = captor.getValue();
        assertThat(saved).hasSize(3);
        assertThat(saved.get(0).getRarity()).isNull();
        assertThat(saved.get(1).getRarity()).isEqualTo("RARE");
        assertThat(saved.get(1).isRequiresAttunement()).isTrue();
        assertThat(saved.get(1).getAttunementNote()).isEqualTo("by a paladin");
        assertThat(saved.get(2).getRarity()).isNull();
        assertThat(saved.get(2).isRequiresAttunement()).isFalse();
    }

    @Test
    void importShop_throws400_andWritesNothing_whenACustomLinesMagicFieldsAreWrong() {
        when(campaignService.findByIdForDm(1L, dmId)).thenReturn(new Campaign());

        // a custom artifact
        assertThatThrownBy(() -> service.importShop(1L, new ImportShopRequest("Relics", null, List.of(
                new ImportShopRequest.Item(null, 1.0, "Crown of Ages", null, null, null, null, null, null,
                        "artifact", true, null))), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    assertThat(status(e)).isEqualTo(400);
                    assertThat(((ResponseStatusException) e).getReason()).isEqualTo(
                            "Artifacts have no price and cannot be sold in a shop: Crown of Ages");
                });
        // an unknown rarity
        assertThatThrownBy(() -> service.importShop(1L, new ImportShopRequest("Relics", null, List.of(
                new ImportShopRequest.Item(null, 1.0, "Charm", null, null, null, null, null, null,
                        "shiny", null, null))), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        // a rarity on a catalog line
        assertThatThrownBy(() -> service.importShop(1L, new ImportShopRequest("Relics", null, List.of(
                new ImportShopRequest.Item("longsword", null, null, null, null, null, null, null, null,
                        "rare", null, null))), dmId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(status(e)).isEqualTo(400));
        verify(shopRepository, never()).save(any());
        verify(shopItemRepository, never()).saveAll(any());
    }

    // --- helpers ---

    private static int status(Throwable e) {
        return ((ResponseStatusException) e).getStatusCode().value();
    }

    private static ShopItem shopItem(Long id, String key, Long priceCp) {
        ShopItem i = new ShopItem();
        i.setId(id);
        i.setShopId(5L);
        i.setCatalogItemKey(key);
        i.setPriceCp(priceCp);
        return i;
    }

    private static SrdItem srd(String key, String name, long costCp) {
        SrdItem s = new SrdItem();
        s.setItemKey(key);
        s.setName(name);
        s.setCategory("WEAPON");
        s.setCostCp(costCp);
        s.setDetails("{\"damage\":\"1d8 slashing\"}");
        return s;
    }
}
