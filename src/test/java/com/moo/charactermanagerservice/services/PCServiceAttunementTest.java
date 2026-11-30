package com.moo.charactermanagerservice.services;

import com.moo.charactermanagerservice.dto.AttunementResult;
import com.moo.charactermanagerservice.dto.SetAttunementRequest;
import com.moo.charactermanagerservice.exceptions.PCNotFoundException;
import com.moo.charactermanagerservice.models.Campaign;
import com.moo.charactermanagerservice.models.PC;
import com.moo.charactermanagerservice.repositories.CampaignRepository;
import com.moo.charactermanagerservice.repositories.CombatSessionRepository;
import com.moo.charactermanagerservice.repositories.PCRepository;
import com.moo.charactermanagerservice.repositories.PcNoteRepository;
import com.moo.charactermanagerservice.repositories.SessionParticipantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Attunement on the PC write paths: the endpoint
 * ({@code PUT /{id}/inventory/{index}/attunement}: who may, what it saves, that a refusal
 * changes nothing) and the whole-sheet saves, which fit the inventory a client wrote to the
 * same rules. The rules themselves are {@link AttunementRulesTest}'s.
 */
@ExtendWith(MockitoExtension.class)
class PCServiceAttunementTest {

    private static final String LIMIT = "Already attuned to 3 items. End one attunement first.";
    private static final String STALE = "Inventory changed. Refresh and try again.";

    @Mock
    private PCRepository pcRepository;
    @Mock
    private LevelUpService levelUpService;
    @Mock
    private CampaignRepository campaignRepository;
    @Mock
    private PcNoteRepository pcNoteRepository;
    @Mock
    private PcActivityLogService activityLogService;
    @Mock
    private CombatSessionRepository sessionRepository;
    @Mock
    private SessionParticipantRepository participantRepository;
    @Mock
    private CombatLogService combatLogService;

    @InjectMocks
    private PCService pcService;

    private UUID ownerId;
    private UUID strangerId;
    private UUID dmId;

    @BeforeEach
    void setUp() {
        ownerId = UUID.randomUUID();
        strangerId = UUID.randomUUID();
        dmId = UUID.randomUUID();
    }

    /** A magic item line that requires attunement. */
    private static String item(String name, boolean attuned) {
        return "{\"name\":\"" + name + "\",\"qty\":1,\"rarity\":\"RARE\",\"requiresAttunement\":true"
                + (attuned ? ",\"attuned\":true" : "") + "}";
    }

    private static String inventory(String... lines) {
        return "[" + String.join(",", lines) + "]";
    }

    private static SetAttunementRequest attune(String name) {
        return new SetAttunementRequest(true, name);
    }

    private static SetAttunementRequest end(String name) {
        return new SetAttunementRequest(false, name);
    }

    private PC character(Long campaignId, String inventoryJson) {
        PC pc = new PC();
        pc.setId(1L);
        pc.setName("Aelindra");
        pc.setClazz("Wizard");
        pc.setLevel((short) 5);
        pc.setUserId(ownerId);
        pc.setCampaignId(campaignId);
        pc.setInventory(inventoryJson);
        return pc;
    }

    /** A character stored behind the row lock; in campaign 7 its DM is {@link #dmId}. */
    private PC locked(Long campaignId, String inventoryJson) {
        PC pc = character(campaignId, inventoryJson);
        lenient().when(pcRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pc));
        lenient().when(pcRepository.save(any(PC.class))).thenAnswer(inv -> inv.getArgument(0));
        stubCampaign(campaignId);
        return pc;
    }

    /** The same character as the whole-sheet saves load it (no lock). */
    private PC stored(Long campaignId, String inventoryJson) {
        PC pc = character(campaignId, inventoryJson);
        lenient().when(pcRepository.findById(1L)).thenReturn(Optional.of(pc));
        lenient().when(pcRepository.save(any(PC.class))).thenAnswer(inv -> inv.getArgument(0));
        stubCampaign(campaignId);
        return pc;
    }

    private void stubCampaign(Long campaignId) {
        if (campaignId == null) return;
        Campaign campaign = new Campaign();
        campaign.setId(campaignId);
        campaign.setDmUserId(dmId);
        lenient().when(campaignRepository.findById(campaignId)).thenReturn(Optional.of(campaign));
    }

    private static void assertRefused(Runnable call, int status, String reason) {
        assertThatThrownBy(call::run)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException refusal = (ResponseStatusException) e;
                    assertThat(refusal.getStatusCode().value()).isEqualTo(status);
                    assertThat(refusal.getReason()).isEqualTo(reason);
                });
    }

    // --- PUT /{id}/inventory/{index}/attunement: who may ---

    @Test
    void theOwner_attunes_andGetsTheWholeInventoryBack() {
        PC pc = locked(null, inventory("{\"name\":\"Torch\",\"qty\":1}", item("Ring of Stars", false)));

        AttunementResult result = pcService.setAttunement(1L, 1, attune("Ring of Stars"), ownerId);

        assertThat(result.inventory()).hasSize(2);
        assertThat(result.inventory().get(0)).containsEntry("name", "Torch").doesNotContainKey("attuned");
        assertThat(result.inventory().get(1)).containsEntry("name", "Ring of Stars").containsEntry("attuned", true);
        assertThat(pc.getInventory()).isEqualTo(inventory("{\"name\":\"Torch\",\"qty\":1}", item("Ring of Stars", true)));
        verify(pcRepository).findByIdForUpdate(1L); // the inventory is read-modify-write
        verify(pcRepository).save(pc);
    }

    @Test
    void theOwner_inACampaign_attunesToo() {
        PC pc = locked(7L, inventory(item("Ring of Stars", false)));

        pcService.setAttunement(1L, 0, attune("Ring of Stars"), ownerId);

        assertThat(pc.getInventory()).isEqualTo(inventory(item("Ring of Stars", true)));
    }

    @Test
    void theCampaignDm_attunes_andEnds_aMembersAttunement() {
        PC pc = locked(7L, inventory(item("Ring of Stars", false), item("Cloak", true)));

        pcService.setAttunement(1L, 0, attune("Ring of Stars"), dmId);
        AttunementResult result = pcService.setAttunement(1L, 1, end("Cloak"), dmId);

        assertThat(result.inventory().get(0)).containsEntry("attuned", true);
        assertThat(result.inventory().get(1)).doesNotContainKey("attuned");
        assertThat(pc.getInventory()).isEqualTo(inventory(item("Ring of Stars", true), item("Cloak", false)));
    }

    @Test
    void aStranger_gets403_andNothingIsSaved() {
        String held = inventory(item("Ring of Stars", false));
        PC inCampaign = locked(7L, held);

        assertRefused(() -> pcService.setAttunement(1L, 0, attune("Ring of Stars"), strangerId),
                403, "Access denied");
        assertThat(inCampaign.getInventory()).isEqualTo(held);

        // a character in no campaign has no DM: only its owner may
        PC alone = locked(null, held);
        assertRefused(() -> pcService.setAttunement(1L, 0, attune("Ring of Stars"), dmId),
                403, "Character is not part of a campaign");
        assertThat(alone.getInventory()).isEqualTo(held);
        verify(pcRepository, never()).save(any());
    }

    @Test
    void anUnknownCharacter_is404() {
        when(pcRepository.findByIdForUpdate(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> pcService.setAttunement(9L, 0, attune("Ring"), ownerId))
                .isInstanceOf(PCNotFoundException.class);
    }

    // --- the endpoint: what it refuses ---

    @Test
    void aLineThatMoved_is409_andNothingIsSaved() {
        String held = inventory(item("Cloak", false), item("Ring of Stars", false));
        PC pc = locked(null, held);

        // the client still thinks the ring is first
        assertRefused(() -> pcService.setAttunement(1L, 0, attune("Ring of Stars"), ownerId), 409, STALE);
        assertRefused(() -> pcService.setAttunement(1L, 2, attune("Ring of Stars"), ownerId), 409, STALE);
        assertRefused(() -> pcService.setAttunement(1L, 0, end("Ring of Stars"), ownerId), 409, STALE);

        assertThat(pc.getInventory()).isEqualTo(held);
        verify(pcRepository, never()).save(any());
    }

    @Test
    void aFourthItem_is409_untilOneAttunementEnds() {
        PC pc = locked(7L, inventory(item("Ring", true), item("Cloak", true), item("Staff", true), item("Helm", false)));

        assertRefused(() -> pcService.setAttunement(1L, 3, attune("Helm"), ownerId), 409, LIMIT);
        assertRefused(() -> pcService.setAttunement(1L, 3, attune("Helm"), dmId), 409, LIMIT); // the DM too
        verify(pcRepository, never()).save(any());

        pcService.setAttunement(1L, 1, end("Cloak"), ownerId);
        pcService.setAttunement(1L, 3, attune("Helm"), ownerId);

        assertThat(pc.getInventory()).isEqualTo(
                inventory(item("Ring", true), item("Cloak", false), item("Staff", true), item("Helm", true)));
    }

    @Test
    void anItemThatNeedsNoAttunement_is400_andADroppedOne_is409() {
        String held = inventory("{\"name\":\"Torch\",\"qty\":1}",
                "{\"name\":\"Lost Ring\",\"qty\":1,\"requiresAttunement\":true,\"status\":\"dropped\"}");
        PC pc = locked(null, held);

        assertRefused(() -> pcService.setAttunement(1L, 0, attune("Torch"), ownerId),
                400, "This item does not require attunement");
        assertRefused(() -> pcService.setAttunement(1L, 1, attune("Lost Ring"), ownerId),
                409, "Dropped items cannot be attuned");

        assertThat(pc.getInventory()).isEqualTo(held);
        verify(pcRepository, never()).save(any());
    }

    @Test
    void aBodyWithoutAttuned_is400() {
        locked(null, inventory(item("Ring", false)));

        assertRefused(() -> pcService.setAttunement(1L, 0, null, ownerId), 400, "attuned is required");
        assertRefused(() -> pcService.setAttunement(1L, 0, new SetAttunementRequest(null, "Ring"), ownerId),
                400, "attuned is required");
        verify(pcRepository, never()).save(any());
    }

    @Test
    void aCallThatChangesNothing_is200_andSavesNothing() {
        String held = inventory(item("Ring", true), item("Cloak", false));
        PC pc = locked(null, held);

        AttunementResult again = pcService.setAttunement(1L, 0, attune("Ring"), ownerId);
        AttunementResult nothingToEnd = pcService.setAttunement(1L, 1, end("Cloak"), ownerId);

        assertThat(again.inventory().get(0)).containsEntry("attuned", true);
        assertThat(nothingToEnd.inventory().get(1)).doesNotContainKey("attuned");
        assertThat(pc.getInventory()).isSameAs(held);
        verify(pcRepository, never()).save(any());
    }

    @Test
    void anEmptyOrMissingInventory_is409_notAnError() {
        locked(null, null);

        assertRefused(() -> pcService.setAttunement(1L, 0, attune("Ring"), ownerId), 409, STALE);
    }

    // --- the whole-sheet saves fit the inventory to the same rules ---

    private PC body(Long campaignId, String inventoryJson) {
        return character(campaignId, inventoryJson);
    }

    @Test
    void anOwnersSave_endsAttunement_onADroppedLine_andOnOneThatNeedsNone() {
        stored(null, inventory(item("Ring", true), item("Cloak", true)));
        PC sent = body(null, inventory(item("Ring", true),
                // the player dropped the cloak on the sheet
                "{\"name\":\"Cloak\",\"qty\":1,\"requiresAttunement\":true,\"status\":\"dropped\",\"attuned\":true}",
                "{\"name\":\"Torch\",\"qty\":1,\"attuned\":true}"));

        PC saved = pcService.updatePC(sent, ownerId);

        assertThat(saved.getInventory()).isEqualTo(inventory(item("Ring", true),
                "{\"name\":\"Cloak\",\"qty\":1,\"requiresAttunement\":true,\"status\":\"dropped\"}",
                "{\"name\":\"Torch\",\"qty\":1}"));
    }

    @Test
    void anOwnersSave_withAFourthAttunement_is400_andSavesNothing() {
        stored(7L, inventory(item("Ring", true), item("Cloak", true), item("Staff", true), item("Helm", false)));
        PC sent = body(7L, inventory(item("Ring", true), item("Cloak", true), item("Staff", true), item("Helm", true)));

        assertRefused(() -> pcService.updatePC(sent, ownerId), 400, LIMIT);

        verify(pcRepository, never()).save(any());
    }

    @Test
    void anOwnersSave_leavesAnInventoryWithoutAttunement_asTheVerySameText() {
        String mundane = "[ {\"qty\":2, \"name\":\"Longsword\", \"weight\":3.0},{\"name\":\"Torch\"} ]";
        stored(null, "[]");
        PC sent = body(null, mundane);

        assertThat(pcService.updatePC(sent, ownerId).getInventory()).isSameAs(mundane);

        // and a body that carries no inventory at all still saves
        PC without = body(null, null);
        assertThat(pcService.updatePC(without, ownerId).getInventory()).isNull();
    }

    @Test
    void anOwnersSave_keepsThreeAttunements() {
        String three = inventory(item("Ring", true), item("Cloak", true), item("Staff", true));
        stored(7L, "[]");

        assertThat(pcService.updatePC(body(7L, three), ownerId).getInventory()).isSameAs(three);
    }

    @Test
    void aDmsSave_followsTheSameRules() {
        stored(7L, inventory(item("Ring", true)));
        // a DM grant written into the JSON, already marked attuned, next to a mundane one
        PC granted = body(7L, inventory(item("Ring", true), item("Staff of Embers", true),
                "{\"name\":\"Rope\",\"qty\":1,\"attuned\":true}"));

        PC saved = pcService.updatePCAsDm(granted, null, dmId);

        assertThat(saved.getInventory()).isEqualTo(inventory(item("Ring", true), item("Staff of Embers", true),
                "{\"name\":\"Rope\",\"qty\":1}"));

        PC tooMany = body(7L, inventory(item("Ring", true), item("Cloak", true), item("Staff", true), item("Helm", true)));
        assertRefused(() -> pcService.updatePCAsDm(tooMany, null, dmId), 400, LIMIT);
        verify(pcRepository).save(any(PC.class)); // only the first save went through
    }

    @Test
    void aNewCharacter_followsTheSameRules() {
        when(pcRepository.saveAndFlush(any(PC.class))).thenAnswer(inv -> inv.getArgument(0));
        PC created = body(null, inventory(item("Ring", true), "{\"name\":\"Torch\",\"qty\":1,\"attuned\":true}"));

        assertThat(pcService.addPC(created).getInventory())
                .isEqualTo(inventory(item("Ring", true), "{\"name\":\"Torch\",\"qty\":1}"));

        PC tooMany = body(null, inventory(item("Ring", true), item("Cloak", true), item("Staff", true), item("Helm", true)));
        assertRefused(() -> pcService.addPC(tooMany), 400, LIMIT);
        verify(pcRepository).saveAndFlush(any(PC.class)); // only the first one was created
    }
}
