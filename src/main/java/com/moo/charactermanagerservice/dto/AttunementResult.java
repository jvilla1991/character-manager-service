package com.moo.charactermanagerservice.dto;

import java.util.List;
import java.util.Map;

/** The character's whole inventory after an attunement change. */
public record AttunementResult(List<Map<String, Object>> inventory) {}
