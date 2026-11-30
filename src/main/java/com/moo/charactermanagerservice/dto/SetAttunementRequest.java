package com.moo.charactermanagerservice.dto;

/**
 * Attune a character to one of its items, or end that attunement
 * ({@code PUT /api/v1/pc/{id}/inventory/{index}/attunement}). {@code attuned}
 * is the state wanted; {@code name} is the name of the line at that position
 * as the client sees it, so a list that changed in the meantime is noticed
 * instead of the wrong item being attuned.
 */
public record SetAttunementRequest(Boolean attuned, String name) {}
