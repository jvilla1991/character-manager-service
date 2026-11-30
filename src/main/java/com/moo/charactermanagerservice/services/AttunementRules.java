package com.moo.charactermanagerservice.services;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Attunement: the bond a character forms with a magic item that requires it.
 * It lives on the inventory line as {@code attuned: true} and the key is
 * absent otherwise. The rules, held here so every path that writes an
 * inventory agrees:
 *
 * <ul>
 *   <li>only a line with {@code requiresAttunement: true} can be attuned;</li>
 *   <li>a dropped line ({@code status: "dropped"}) cannot be;</li>
 *   <li>a character is attuned to at most {@value #MAX_ATTUNED} items;</li>
 *   <li>ending an attunement is always allowed.</li>
 * </ul>
 *
 * The note on who may attune ({@code attunementNote}, e.g. "by a wizard") is
 * shown to the table and never checked here. Attunement changes no number on
 * the sheet: an item's effects stay text.
 */
final class AttunementRules {

    /** How many items a character can be attuned to at once. */
    static final int MAX_ATTUNED = 3;

    static final String LIMIT_MESSAGE = "Already attuned to 3 items. End one attunement first.";
    static final String STALE_MESSAGE = "Inventory changed. Refresh and try again.";

    private static final String ATTUNED = "attuned";

    private static final ObjectMapper JSON = new ObjectMapper();
    // Decimals are read exactly, so an inventory that has to be written back keeps
    // every number as the client sent it (3.0 stays 3.0).
    private static final ObjectReader READER = JSON.readerFor(Object.class)
            .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private AttunementRules() {}

    /** True for a line the character is attuned to. */
    static boolean isAttuned(Map<?, ?> line) {
        return Boolean.TRUE.equals(line.get(ATTUNED)) && canHoldAttunement(line);
    }

    /** How many lines the character is attuned to. */
    static int attunedCount(List<Map<String, Object>> inventory) {
        return (int) inventory.stream().filter(AttunementRules::isAttuned).count();
    }

    /** End a line's attunement, as when the item leaves the character. */
    static void clear(Map<String, Object> line) {
        line.remove(ATTUNED);
    }

    /**
     * Attune the character to the line at {@code index}, or end that attunement.
     * {@code name} is the line's name as the caller sees it: a different name at
     * that position means the inventory moved under the caller.
     *
     * <p>409 for a position that does not exist or a name that does not match,
     * for a dropped line, and for a fourth attunement; 400 for a line that does
     * not require attunement. Ending an attunement is never refused, and
     * attuning a line that already is attuned changes nothing.
     *
     * @return true when the inventory changed and has to be saved
     */
    static boolean setAttuned(List<Map<String, Object>> inventory, Integer index, String name, boolean attuned) {
        if (index == null || index < 0 || index >= inventory.size()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, STALE_MESSAGE);
        }
        Map<String, Object> line = inventory.get(index);
        String lineName = line.get("name") instanceof String text ? text : null;
        if (!Objects.equals(lineName, name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, STALE_MESSAGE);
        }
        if (!attuned) {
            return line.remove(ATTUNED) != null;
        }
        if (isDropped(line)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Dropped items cannot be attuned");
        }
        if (!requiresAttunement(line)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This item does not require attunement");
        }
        if (isAttuned(line)) {
            return false;
        }
        if (attunedCount(inventory) >= MAX_ATTUNED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, LIMIT_MESSAGE);
        }
        line.put(ATTUNED, true);
        return true;
    }

    /**
     * Fit an inventory a client wrote to the rules, for the whole-sheet saves:
     * {@code attuned} is removed from a line that is dropped or does not require
     * attunement, and anything but {@code true} under that key is removed too.
     * 400 when more than {@value #MAX_ATTUNED} lines are still attuned, so the
     * limit holds whichever path writes the inventory.
     *
     * <p>An inventory that needs no change is returned as the very same text
     * (never re-serialized), and so is one that is null, blank, or not a JSON
     * array: those are not this rule's to repair.
     */
    static String normalizeJson(String inventoryJson) {
        if (inventoryJson == null || inventoryJson.isBlank()) return inventoryJson;
        Object parsed;
        try {
            parsed = READER.readValue(inventoryJson);
        } catch (JsonProcessingException e) {
            return inventoryJson;
        }
        if (!(parsed instanceof List<?> lines)) return inventoryJson;

        boolean changed = false;
        int attuned = 0;
        for (Object element : lines) {
            if (!(element instanceof Map<?, ?> line) || !line.containsKey(ATTUNED)) continue;
            if (isAttuned(line)) {
                attuned++;
            } else {
                line.remove(ATTUNED);
                changed = true;
            }
        }
        if (attuned > MAX_ATTUNED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, LIMIT_MESSAGE);
        }
        if (!changed) return inventoryJson;
        try {
            return JSON.writeValueAsString(lines);
        } catch (JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to serialize inventory");
        }
    }

    private static boolean canHoldAttunement(Map<?, ?> line) {
        return requiresAttunement(line) && !isDropped(line);
    }

    private static boolean requiresAttunement(Map<?, ?> line) {
        return Boolean.TRUE.equals(line.get("requiresAttunement"));
    }

    private static boolean isDropped(Map<?, ?> line) {
        return "dropped".equals(line.get("status"));
    }
}
