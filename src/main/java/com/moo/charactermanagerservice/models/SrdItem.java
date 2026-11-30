package com.moo.charactermanagerservice.models;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.Getter;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * One entry in the read-only SRD reference catalog (seeded by Flyway, never
 * mutated at runtime). {@code category} discriminates the slice
 * (WEAPON / ARMOR / MATERIAL_COMPONENT); slice-specific attributes live in the
 * {@code details} JSON-TEXT column, matching the house JSON-as-TEXT style.
 * Prices are stored in copper ({@code costCp}) so the coin math stays
 * integer-only (1 gp = 100 cp).
 */
@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
@Entity
@Table(name = "srd_item")
public class SrdItem implements Serializable, MagicItemFields {

    public SrdItem() {}

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String itemKey;
    private String name;
    private String category;
    private Long costCp;
    private BigDecimal weight;
    private BigDecimal bulk;   // Darker Dungeons object bulk (0.2/1/2/3/6/9; packs & vehicles carry larger totals); null = derive from weight
    private String source;

    // Magic items (V67). All three are unset on a mundane item.
    private String rarity;              // COMMON | UNCOMMON | RARE | VERY_RARE | LEGENDARY | ARTIFACT; null = mundane
    private boolean requiresAttunement; // works only while a character is attuned to it
    private String attunementNote;      // who may attune, e.g. "by a wizard"; shown, never enforced

    @Column(columnDefinition = "TEXT")
    private String details;

    public void setId(Long id) { this.id = id; }
    public void setItemKey(String itemKey) { this.itemKey = itemKey; }
    public void setName(String name) { this.name = name; }
    public void setCategory(String category) { this.category = category; }
    public void setCostCp(Long costCp) { this.costCp = costCp; }
    public void setWeight(BigDecimal weight) { this.weight = weight; }
    public void setBulk(BigDecimal bulk) { this.bulk = bulk; }
    public void setSource(String source) { this.source = source; }
    @Override public void setRarity(String rarity) { this.rarity = rarity; }
    @Override public void setRequiresAttunement(boolean requiresAttunement) { this.requiresAttunement = requiresAttunement; }
    @Override public void setAttunementNote(String attunementNote) { this.attunementNote = attunementNote; }
    public void setDetails(String details) { this.details = details; }
}
