package com.moo.charactermanagerservice.controllers;

import com.moo.charactermanagerservice.dto.LevelUpPreview;
import com.moo.charactermanagerservice.dto.LevelUpRequest;
import com.moo.charactermanagerservice.dto.RestoreSpellSlotsRequest;
import com.moo.charactermanagerservice.dto.AttunementResult;
import com.moo.charactermanagerservice.dto.SetAttunementRequest;
import com.moo.charactermanagerservice.dto.SetPetRequest;
import com.moo.charactermanagerservice.dto.SpellSlotResult;
import com.moo.charactermanagerservice.dto.SpendSpellSlotRequest;
import com.moo.charactermanagerservice.dto.UpdatePcAsDmRequest;
import com.moo.charactermanagerservice.dto.User;
import com.moo.charactermanagerservice.exceptions.PCNotFoundException;
import com.moo.charactermanagerservice.models.PC;
import com.moo.charactermanagerservice.services.PCService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for PCController — exercises controller logic directly without the
 * Spring MVC / security filter stack. Security integration is covered separately.
 */
@ExtendWith(MockitoExtension.class)
class PCControllerTest {

    @InjectMocks
    private PCController pcController;

    @Mock
    private PCService pcService;

    private UUID ownerId;
    private User owner;
    private PC pc;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        ownerId = UUID.randomUUID();

        owner = new User();
        owner.setUuid(ownerId);
        owner.setUserName("testuser");
        owner.setFirstName("Test");

        pc = new PC();
        pc.setId(1L);
        pc.setName("Aelindra");
        pc.setClazz("Wizard");
        pc.setLevel((short) 1);
        pc.setUserId(ownerId);

        auth = new UsernamePasswordAuthenticationToken(owner, null, owner.getAuthorities());
    }

    // --- GET /all ---

    @Test
    void getAllPCsForUser_returns200_withList() {
        when(pcService.findAllPCsForUser(ownerId)).thenReturn(List.of(pc));

        ResponseEntity<List<PC>> response = pcController.getAllPCsForUser(auth);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsExactly(pc);
    }

    @Test
    void getAllPCsForUser_returns200_withEmptyList() {
        when(pcService.findAllPCsForUser(ownerId)).thenReturn(List.of());

        ResponseEntity<List<PC>> response = pcController.getAllPCsForUser(auth);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEmpty();
    }

    // --- GET /find/{id} ---

    @Test
    void getPC_returns200_whenOwner() {
        when(pcService.findPCByIdForUser(1L, ownerId)).thenReturn(pc);

        ResponseEntity<PC> response = pcController.getPC(1L, auth);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(pc);
    }

    @Test
    void getPC_propagates403_whenNotOwner() {
        when(pcService.findPCByIdForUser(1L, ownerId))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));

        assertThatThrownBy(() -> pcController.getPC(1L, auth))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(403));
    }

    @Test
    void getPC_propagates404_whenNotFound() {
        when(pcService.findPCByIdForUser(99L, ownerId))
                .thenThrow(new PCNotFoundException("PC not found with id 99"));

        assertThatThrownBy(() -> pcController.getPC(99L, auth))
                .isInstanceOf(PCNotFoundException.class);
    }

    // --- POST /add ---

    @Test
    void createPC_returns201_setsOwnershipAndPlayerName() {
        PC incoming = new PC();
        incoming.setName("Milo");
        incoming.setClazz("Rogue");

        PC saved = new PC();
        saved.setId(2L);
        saved.setName("Milo");
        saved.setLevel((short) 1);
        saved.setUserId(ownerId);

        when(pcService.addPC(any(PC.class))).thenReturn(saved);

        ResponseEntity<PC> response = pcController.createPC(auth, incoming);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isSameAs(saved);

        // Verify the controller stamped userId and playerName before calling the service
        verify(pcService).addPC(argThat(p ->
                ownerId.equals(p.getUserId()) && "Test".equals(p.getPlayerName())
        ));
    }

    // --- PUT /{id} ---

    @Test
    void updatePC_returns200_andStampsId() {
        PC incoming = new PC();
        incoming.setName("Aelindra Updated");

        when(pcService.updatePC(any(PC.class), eq(ownerId))).thenReturn(pc);

        ResponseEntity<PC> response = pcController.updatePC(1L, auth, incoming);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        // Controller must stamp the path id onto the body before delegating
        verify(pcService).updatePC(argThat(p -> Long.valueOf(1L).equals(p.getId())), eq(ownerId));
    }

    @Test
    void updatePC_propagates403_whenNotOwner() {
        when(pcService.updatePC(any(PC.class), eq(ownerId)))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));

        assertThatThrownBy(() -> pcController.updatePC(1L, auth, pc))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(403));
    }

    // --- GET /{id}/as-dm ---

    @Test
    void getPCAsDm_returns200_whenCallerRunsTheCampaign() {
        when(pcService.findPCByIdForDm(1L, ownerId)).thenReturn(pc);

        ResponseEntity<PC> response = pcController.getPCAsDm(1L, auth);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(pc);
    }

    @Test
    void getPCAsDm_propagates403_whenNotTheDm() {
        when(pcService.findPCByIdForDm(1L, ownerId))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));

        assertThatThrownBy(() -> pcController.getPCAsDm(1L, auth))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(403));
    }

    // --- PUT /{id}/as-dm ---

    @Test
    void updatePCAsDm_returns200_andStampsId() {
        PC incoming = new PC();
        incoming.setName("Aelindra Updated");
        UpdatePcAsDmRequest request = new UpdatePcAsDmRequest(incoming, null);

        when(pcService.updatePCAsDm(any(PC.class), isNull(), eq(ownerId))).thenReturn(pc);

        ResponseEntity<PC> response = pcController.updatePCAsDm(1L, auth, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        // Controller must stamp the path id onto the body before delegating
        verify(pcService).updatePCAsDm(argThat(p -> Long.valueOf(1L).equals(p.getId())), isNull(), eq(ownerId));
    }

    @Test
    void updatePCAsDm_passesTheDescriptionThrough() {
        PC incoming = new PC();
        incoming.setName("Aelindra Updated");
        UpdatePcAsDmRequest request = new UpdatePcAsDmRequest(incoming, "DM changed AC 15 -> 16");

        when(pcService.updatePCAsDm(any(PC.class), eq("DM changed AC 15 -> 16"), eq(ownerId))).thenReturn(pc);

        pcController.updatePCAsDm(1L, auth, request);

        verify(pcService).updatePCAsDm(any(PC.class), eq("DM changed AC 15 -> 16"), eq(ownerId));
    }

    @Test
    void updatePCAsDm_throws400_whenPcIsNull() {
        UpdatePcAsDmRequest request = new UpdatePcAsDmRequest(null, "some description");

        assertThatThrownBy(() -> pcController.updatePCAsDm(1L, auth, request))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(400));

        verifyNoInteractions(pcService);
    }

    @Test
    void updatePCAsDm_propagates403_whenNotTheDm() {
        UpdatePcAsDmRequest request = new UpdatePcAsDmRequest(pc, null);
        when(pcService.updatePCAsDm(any(PC.class), isNull(), eq(ownerId)))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));

        assertThatThrownBy(() -> pcController.updatePCAsDm(1L, auth, request))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(403));
    }

    // --- GET /{id}/level-up/preview ---

    @Test
    void previewLevelUp_returns200_withPreview() {
        LevelUpPreview preview = new LevelUpPreview(4, 5, 10, 3, 9, 39, 2, 3, Map.of(), Map.of(), false, List.of(), false, List.of(), List.of(), 0, 0, 0, 0);
        when(pcService.previewLevelUp(1L, ownerId)).thenReturn(preview);

        ResponseEntity<LevelUpPreview> response = pcController.previewLevelUp(1L, auth);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(preview);
    }

    @Test
    void previewLevelUp_propagates403_whenNotOwner() {
        when(pcService.previewLevelUp(1L, ownerId))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));

        assertThatThrownBy(() -> pcController.previewLevelUp(1L, auth))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(403));
    }

    // --- POST /{id}/level-up ---

    @Test
    void levelUp_returns200_whenOwner() {
        when(pcService.levelUpPC(1L, ownerId, null)).thenReturn(pc);

        ResponseEntity<PC> response = pcController.levelUp(1L, auth, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(pc);
    }

    @Test
    void levelUp_passesChoicesFromBody() {
        LevelUpRequest body = new LevelUpRequest("Life Domain", java.util.Map.of("STR", 2), null, null);
        when(pcService.levelUpPC(1L, ownerId, body)).thenReturn(pc);

        pcController.levelUp(1L, auth, body);

        verify(pcService).levelUpPC(1L, ownerId, body);
    }

    @Test
    void levelUp_propagates403_whenNotOwner() {
        when(pcService.levelUpPC(1L, ownerId, null))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));

        assertThatThrownBy(() -> pcController.levelUp(1L, auth, null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(403));
    }

    @Test
    void levelUp_propagates409_whenAtMaxLevel() {
        when(pcService.levelUpPC(1L, ownerId, null))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Character is already at the maximum level (20)"));

        assertThatThrownBy(() -> pcController.levelUp(1L, auth, null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(409));
    }

    // --- GET /{id}/level-up/preview/as-dm ---

    @Test
    void previewLevelUpAsDm_returns200_withPreview() {
        LevelUpPreview preview = new LevelUpPreview(4, 5, 10, 3, 9, 39, 2, 3, Map.of(), Map.of(), false, List.of(), false, List.of(), List.of(), 0, 0, 0, 0);
        when(pcService.previewLevelUpAsDm(1L, ownerId)).thenReturn(preview);

        ResponseEntity<LevelUpPreview> response = pcController.previewLevelUpAsDm(1L, auth);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(preview);
    }

    @Test
    void previewLevelUpAsDm_propagates403_whenNotTheDm() {
        when(pcService.previewLevelUpAsDm(1L, ownerId))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));

        assertThatThrownBy(() -> pcController.previewLevelUpAsDm(1L, auth))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(403));
    }

    // --- POST /{id}/level-up/as-dm ---

    @Test
    void levelUpAsDm_returns200_andPassesChoicesFromBody() {
        LevelUpRequest body = new LevelUpRequest("Life Domain", Map.of("STR", 2), null, null);
        when(pcService.levelUpPCAsDm(1L, ownerId, body)).thenReturn(pc);

        ResponseEntity<PC> response = pcController.levelUpAsDm(1L, auth, body);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(pc);
        verify(pcService).levelUpPCAsDm(1L, ownerId, body);
    }

    @Test
    void levelUpAsDm_propagates403_whenNotTheDm() {
        when(pcService.levelUpPCAsDm(1L, ownerId, null))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));

        assertThatThrownBy(() -> pcController.levelUpAsDm(1L, auth, null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(403));
    }

    // --- DELETE /delete/{id} ---

    @Test
    void deletePC_returns204_whenOwner() {
        doNothing().when(pcService).deletePC(1L, ownerId);

        ResponseEntity<Void> response = pcController.deletePC(1L, auth);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(pcService).deletePC(1L, ownerId);
    }

    @Test
    void deletePC_propagates403_whenNotOwner() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"))
                .when(pcService).deletePC(1L, ownerId);

        assertThatThrownBy(() -> pcController.deletePC(1L, auth))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(403));
    }

    // --- PUT /{id}/pet ---

    @Test
    void setPetFamily_delegatesTheFamily_andANullToClear() {
        when(pcService.setPetFamily(1L, "Wolf", ownerId)).thenReturn(pc);
        ResponseEntity<PC> set = pcController.setPetFamily(1L, new SetPetRequest("Wolf"), auth);
        assertThat(set.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(set.getBody()).isSameAs(pc);

        when(pcService.setPetFamily(1L, null, ownerId)).thenReturn(pc);
        assertThat(pcController.setPetFamily(1L, new SetPetRequest(null), auth).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        verify(pcService).setPetFamily(1L, null, ownerId);
    }

    // --- PUT /{id}/inventory/{index}/attunement ---

    @Test
    void setAttunement_returns200_withTheInventory_andPassesTheIndexAndBody() {
        SetAttunementRequest body = new SetAttunementRequest(true, "Cloak of Stars");
        AttunementResult result = new AttunementResult(List.of(Map.of("name", "Cloak of Stars", "attuned", true)));
        when(pcService.setAttunement(1L, 2, body, ownerId)).thenReturn(result);

        ResponseEntity<AttunementResult> response = pcController.setAttunement(1L, 2, body, auth);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(result);
    }

    @Test
    void setAttunement_letsARefusalThrough() {
        SetAttunementRequest body = new SetAttunementRequest(true, "Helm");
        when(pcService.setAttunement(1L, 3, body, ownerId)).thenThrow(new ResponseStatusException(
                HttpStatus.CONFLICT, "Already attuned to 3 items. End one attunement first."));

        assertThatThrownBy(() -> pcController.setAttunement(1L, 3, body, auth))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    // --- PUT /{id}/subclass-choices ---

    @Test
    void setSubclassChoices_returns200_withTheSavedCharacter_andPassesTheBodyAsSent() {
        Map<String, Object> choices = Map.of("arcaneShots", List.of("Banishing Shot", "Seeking Shot"));
        when(pcService.setSubclassChoices(1L, choices, ownerId)).thenReturn(pc);

        ResponseEntity<PC> response = pcController.setSubclassChoices(1L, choices, auth);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(pc);
    }

    @Test
    void setSubclassChoices_passesAMissingBodyOn_andLetsARefusalThrough() {
        when(pcService.setSubclassChoices(1L, null, ownerId))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST, "No subclass choice was sent"));
        assertThatThrownBy(() -> pcController.setSubclassChoices(1L, null, auth))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        Map<String, Object> locked = Map.of("vestigeDomain", "War");
        when(pcService.setSubclassChoices(1L, locked, ownerId))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));
        assertThatThrownBy(() -> pcController.setSubclassChoices(1L, locked, auth))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));
    }

    // --- POST /{id}/spell-slots/spend and /restore ---

    private static final SpellSlotResult SLOTS =
            new SpellSlotResult(1L, Map.of("1", Map.of("max", 4, "used", 1)));

    @Test
    void spendSpellSlot_returns200_withTheSlots_andPassesTheLevel() {
        when(pcService.spendSpellSlot(1L, 3, ownerId)).thenReturn(SLOTS);

        ResponseEntity<SpellSlotResult> response =
                pcController.spendSpellSlot(1L, new SpendSpellSlotRequest(3), auth);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(SLOTS);
    }

    @Test
    void spendSpellSlot_withNoBody_leavesTheLevelToTheService() {
        when(pcService.spendSpellSlot(1L, null, ownerId))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST, "level must be a spell level"));

        assertThatThrownBy(() -> pcController.spendSpellSlot(1L, null, auth))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400");
    }

    @Test
    void spendSpellSlot_propagates409_whenNoSlotIsFree() {
        when(pcService.spendSpellSlot(1L, 3, ownerId))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "No level 3 slot available"));

        assertThatThrownBy(() -> pcController.spendSpellSlot(1L, new SpendSpellSlotRequest(3), auth))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
    }

    @Test
    void restoreSpellSlots_passesALevel_orAll() {
        when(pcService.restoreSpellSlots(1L, 3, false, ownerId)).thenReturn(SLOTS);
        when(pcService.restoreSpellSlots(1L, null, true, ownerId)).thenReturn(SLOTS);

        assertThat(pcController.restoreSpellSlots(1L, new RestoreSpellSlotsRequest(3, null), auth).getBody())
                .isSameAs(SLOTS);
        assertThat(pcController.restoreSpellSlots(1L, new RestoreSpellSlotsRequest(null, true), auth)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(pcService).restoreSpellSlots(1L, 3, false, ownerId);
        verify(pcService).restoreSpellSlots(1L, null, true, ownerId);
    }

    @Test
    void restoreSpellSlots_treatsAMissingBodyOrAFalseAll_asNotAll() {
        when(pcService.restoreSpellSlots(1L, null, false, ownerId)).thenReturn(SLOTS);
        when(pcService.restoreSpellSlots(1L, 2, false, ownerId)).thenReturn(SLOTS);

        pcController.restoreSpellSlots(1L, null, auth);
        pcController.restoreSpellSlots(1L, new RestoreSpellSlotsRequest(2, false), auth);

        verify(pcService).restoreSpellSlots(1L, null, false, ownerId);
        verify(pcService).restoreSpellSlots(1L, 2, false, ownerId);
    }

    @Test
    void restoreSpellSlots_propagates403_forACampaignPlayer() {
        when(pcService.restoreSpellSlots(1L, 3, false, ownerId))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));

        assertThatThrownBy(() -> pcController.restoreSpellSlots(1L, new RestoreSpellSlotsRequest(3, null), auth))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("403");
    }
}
