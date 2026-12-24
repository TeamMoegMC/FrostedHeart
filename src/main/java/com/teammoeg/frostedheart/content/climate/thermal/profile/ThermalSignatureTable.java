/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.profile;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shared immutable whole-block attributes; no shape or per-position cache. */
public final class ThermalSignatureTable {
    public static final int UNRESOLVED = -1;
    private final byte[] ventilation;
    private final byte[] airPermeability;
    private final byte[] floorConductanceScale;
    private final int[] materials;
    private final int[] materialStates;
    private final int[] materialTypes;
    private final int[] contactClasses;
    private final int[] patchesByContactClass;
    private final boolean[] airMatter;
    private final Integer[] payloads;

    private ThermalSignatureTable(List<ResolvedThermalSignature> values) {
        ventilation = new byte[values.size()];
        airPermeability = new byte[values.size()];
        floorConductanceScale = new byte[values.size()];
        materials = new int[values.size()];
        materialStates = new int[values.size()];
        materialTypes = new int[values.size()];
        contactClasses = new int[values.size()];
        var contactIds = new Long2IntOpenHashMap();
        var patches = new IntArrayList();
        patches.add(0); // zero is reserved for a missing contact class
        airMatter = new boolean[values.size()];
        payloads = new Integer[values.size()];
        for (int i = 0; i < values.size(); i++) {
            ResolvedThermalSignature entry = values.get(i);
            ventilation[i] = (byte) entry.ventilation();
            airPermeability[i] = (byte) entry.airPermeability();
            floorConductanceScale[i] = (byte) entry.floorConductanceScale();
            materials[i] = entry.materialProfileId();
            materialStates[i] = entry.materialStateId();
            materialTypes[i] = entry.materialTypeId();
            int facePatches = entry.contactPatches();
            int thermalProfile = entry.airMatter() ? 0 : materials[i];
            int transportKey = (entry.airPermeability() & 0xFF) << 8
                    | (entry.floorConductanceScale() & 0xFF);
            long contactKey = ((long) thermalProfile << 40)
                    | ((long) transportKey << 24)
                    | (Integer.toUnsignedLong(facePatches) & 0xFF_FFFFL);
            int contact = contactIds.get(contactKey);
            if (contact == 0) {
                contact = patches.size();
                patches.add(facePatches);
                contactIds.put(contactKey, contact);
            }
            contactClasses[i] = contact;
            airMatter[i] = entry.airMatter();
            payloads[i] = i;
        }
        patchesByContactClass = patches.toIntArray();
    }
    public boolean valid(int id) { return id >= 0 && id < ventilation.length; }
    public int ventilation(int id) { return valid(id) ? Byte.toUnsignedInt(ventilation[id]) : 0; }
    public int airPermeability(int id) { return valid(id) ? Byte.toUnsignedInt(airPermeability[id]) : 0; }
    public double floorConductanceScale(int id) {
        return valid(id) ? Byte.toUnsignedInt(floorConductanceScale[id]) * 0.01D : 1.0D;
    }
    public int materialProfileId(int id) { return valid(id) ? materials[id] : 0; }
    public boolean isAir(int id) { return valid(id) && airMatter[id]; }
    public int materialStateId(int id) { return valid(id) ? materialStates[id] : -1; }
    /** State IDs describe the world/save state; these attributes determine the physical model. */
    public boolean samePhysicalProperties(int first, int second) {
        return valid(first) && valid(second) && (first == second
                || ventilation[first] == ventilation[second]
                && airPermeability[first] == airPermeability[second]
                && floorConductanceScale[first] == floorConductanceScale[second]
                && materials[first] == materials[second]
                && materialTypes[first] == materialTypes[second]
                && contactClasses[first] == contactClasses[second]
                && airMatter[first] == airMatter[second]);
    }
    public boolean sameMaterialType(int first, int second) {
        return valid(first) && valid(second) && (materialTypes[first] < 0 || materialTypes[second] < 0
                || materialTypes[first] == materialTypes[second]);
    }
    /** Material law/profile and six contact patches, shared by states with identical heat exchange properties. */
    public int contactClass(int signature) { return contactClasses[signature]; }

    /** Occupied quadrants on one face of the material cell. */
    public int facePatches(int id, int face) { return valid(id) ? (patchesByContactClass[contactClasses[id]] >>> (4 * face)) & 15 : 0; }

    /** Open fraction on the passage side of a face ending at a non-ventilated material. */
    public double passageSurfaceFraction(int passage, int target, int face) {
        if (ventilation(passage) == 0 || isAir(passage) || ventilation(target) != 0 || materialProfileId(target) == 0) return 0;
        return (4 - Integer.bitCount(facePatches(passage, face))) * .25;
    }

    /** Effective area for direct conduction between face-adjacent material bodies, in whole faces. */
    public double contactFraction(int first, int second, int firstFace) {
        // Partial solid contact is suspended. Passage openings still use the original face patches.
        // return Integer.bitCount(facePatches(first, firstFace) & facePatches(second, firstFace ^ 1)) * .25;
        return materialProfileId(first) != 0 && materialProfileId(second) != 0 ? 1.0 : 0.0;
    }
    public boolean mergeable(int id) { return isAir(id) && ventilation(id) == 100 && materialProfileId(id) == 0; }
    public Integer uniformPayload(int id) { return id == UNRESOLVED ? UNRESOLVED : payloads[id]; }
    public static Builder builder() { return new Builder(); }
    public static final class Builder {
        private final Map<ResolvedThermalSignature, Integer> ids = new LinkedHashMap<>();
        private final List<ResolvedThermalSignature> values = new ArrayList<>();
        public int intern(ResolvedThermalSignature value) {
            return ids.computeIfAbsent(value, v -> { int id = values.size(); values.add(v); return id; });
        }
        public ThermalSignatureTable build() { return new ThermalSignatureTable(values); }
    }
}
