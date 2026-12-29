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
package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 一次实验条件检查的结果：每行一项条件，带玩家可读的参数、是否满足和所属分级。
 * The outcome of one experiment check: one line per condition, with readable arguments, whether it holds and its tier.
 * <p>
 * Line keys are suffixes of {@code gui.frostedresearch.experiment.}. An argument is literal text, a translation key
 * such as a block or item description id, or a tag id shown by its translated tag name.
 */
public record ExperimentReport(List<Line> lines) {
    public static final ExperimentReport EMPTY = new ExperimentReport(List.of());

    /**
     * 条件分级。基本需求不满足时场地为红，特殊需求或研究员不满足时为橙；实验桌不影响场地颜色，但运行中缺了也会暂停。
     * Condition tiers. A failing base requirement makes the site red, a failing special or researcher requirement
     * orange; the benches do not colour the site, though a running experiment pauses for them too.
     */
    public enum Tier {BASE, SPECIAL, CREW, BENCH}

    /**
     * The site colour: green when every site line holds, orange for special ones, red for base ones.
     */
    public enum Tone {GOOD, WARN, BAD}

    /**
     * @param tag 标签所属注册表（{@code item}、{@code block}、{@code entity_type}、{@code worldgen.biome}），或下面几种特殊参数之一；
     *            普通文字为空 / the tag's registry, one of the special kinds below, or empty for plain text
     */
    public record Arg(String value, boolean translate, String tag) {
        /**
         * A comma-separated list of biome ids and {@code #tags}, shown by their translated names.
         */
        public static final String BIOMES = "~biomes";
        /**
         * A temperature in Celsius, shown in the viewer's unit: a value, or a range written {@code min..max},
         * {@code min..} or {@code ..max}.
         */
        public static final String CELSIUS = "~celsius";
        /**
         * An item, block or entity type by its registry id, so a screen can show its icon.
         */
        public static final String ITEM = "~item", BLOCK = "~block", ENTITY = "~entity";
        /**
         * A tool action such as {@code prospector_pick}; any item that can do it counts.
         */
        public static final String TOOL = "~tool";
        /**
         * 研究员的教育等级（0 到 5），显示成居民名册里的叫法；0 级不作要求，什么也不写。
         * A researcher's education level, 0 to 5, shown by its name on the residents' list; level 0 asks for nothing
         * and shows as empty.
         */
        public static final String EDUCATION = "~education";

        public static Arg biomes(List<String> entries) {
            return new Arg(String.join(",", entries), false, BIOMES);
        }

        public static Arg celsius(String value) {
            return new Arg(value, false, CELSIUS);
        }

        public static Arg text(Object value) {
            return new Arg(String.valueOf(value), false, "");
        }

        public static Arg key(String key) {
            return new Arg(key, true, "");
        }

        public static Arg tag(String registry, String id) {
            return new Arg(id, false, registry);
        }

        public static Arg item(ResourceLocation id) {
            return new Arg(id.toString(), false, ITEM);
        }

        public static Arg block(ResourceLocation id) {
            return new Arg(id.toString(), false, BLOCK);
        }

        public static Arg entity(ResourceLocation id) {
            return new Arg(id.toString(), false, ENTITY);
        }

        public static Arg tool(String action) {
            return new Arg(action, false, TOOL);
        }

        public static Arg education(int level) {
            return new Arg(String.valueOf(level), false, EDUCATION);
        }

        /**
         * Whether this argument names a registry tag.
         */
        public boolean isTag() {
            return !tag.isEmpty() && !tag.startsWith("~");
        }

        /**
         * 固定的写法，两端都能用（例如服务端发出的动作栏消息）：标签有译名用译名，否则写成员名，多个时写「铜板等 3 种」，空标签才写 #id。
         * The text in one fixed form, usable on both sides (e.g. action-bar messages the server writes): a tag's own
         * translation, else its member's name, "Copper Plate or 2 more" for several, and #id only for an empty tag.
         */
        public Component component() {
            return component(-1);
        }

        /**
         * 界面用的写法：{@code step} 为当前秒数时，没有译名的标签按秒轮换成员名，与图标同步；为负数时同 {@link #component()}。
         * The text for screens: with {@code step} the current second, a tag without its own translation cycles through
         * its members' names in step with the icon; a negative step gives {@link #component()}.
         */
        public Component component(int step) {
            if (translate) return Component.translatable(value);
            if (tag.equals(BIOMES)) return biomeList(value, step);
            if (tag.equals(CELSIUS)) return temperature(value);
            if (tag.equals(TOOL)) return Component.translatable("knowledge.frostedresearch.tool_action." + value);
            if (tag.equals(EDUCATION))
                return value.equals("0") ? Component.empty() : Component.translatable("gui.frostedresearch.experiment.education",
                        Component.translatable("gui.frostedheart.town_manager.education_level." + value));
            if (tag.equals(ITEM) || tag.equals(BLOCK) || tag.equals(ENTITY)) {
                ResourceLocation id = ResourceLocation.tryParse(value);
                var member = id == null ? Optional.<TagMembers.Member>empty()
                        : tag.equals(ITEM) ? TagMembers.item(id) : tag.equals(BLOCK) ? TagMembers.block(id) : TagMembers.entity(id);
                return member.map(TagMembers.Member::name).orElse(Component.literal(value));
            }
            if (isTag()) return tagName(tag, value, step);
            return Component.literal(value);
        }

        /**
         * What this argument stands for, with icons: a tag's members, every tool for a tool action, or the one thing.
         */
        public List<TagMembers.Member> members() {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (tag.equals(TOOL)) return TagMembers.tool(value);
            if (id == null) return List.of();
            if (tag.equals(ITEM)) return TagMembers.item(id).map(List::of).orElse(List.of());
            if (tag.equals(BLOCK)) return TagMembers.block(id).map(List::of).orElse(List.of());
            if (tag.equals(ENTITY)) return TagMembers.entity(id).map(List::of).orElse(List.of());
            if (isTag()) return TagMembers.of(tag, id);
            return List.of();
        }

        /**
         * The icons to cycle through, one per member that has one; empty for plain text.
         */
        public List<ItemStack> icons() {
            return members().stream().map(TagMembers.Member::icon).filter(stack -> !stack.isEmpty()).toList();
        }

        /**
         * Whether the name or the icon changes from second to second.
         */
        public boolean cycles() {
            if (tag.equals(BIOMES))
                return java.util.Arrays.stream(value.split(",")).anyMatch(entry -> entry.trim().startsWith("#"));
            return (isTag() || tag.equals(TOOL)) && members().size() > 1;
        }

        private static Component tagName(String registry, String value, int step) {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (id == null) return Component.literal("#" + value);
            String key = "tag." + registry + "." + id.getNamespace() + "." + id.getPath().replace('/', '.');
            if (Language.getInstance().has(key)) return Component.translatable(key);
            List<TagMembers.Member> members = TagMembers.of(registry, id);
            if (members.isEmpty()) return Component.literal("#" + value);
            if (step >= 0) return members.get(step % members.size()).name();
            if (members.size() == 1) return members.get(0).name();
            return Component.translatable("gui.frostedresearch.experiment.tag.members", members.get(0).name(), members.size(), members.size() - 1);
        }

        private static Component biomeList(String value, int step) {
            MutableComponent out = Component.empty();
            String[] entries = value.split(",");
            for (int i = 0; i < entries.length; i++) {
                if (i > 0) out.append(Component.translatable("gui.frostedresearch.experiment.list.separator"));
                String entry = entries[i].trim();
                boolean isTag = entry.startsWith("#");
                ResourceLocation id = ResourceLocation.tryParse(isTag ? entry.substring(1) : entry);
                if (id == null) out.append(entry);
                else if (isTag) out.append(tagName("worldgen.biome", id.toString(), step));
                else
                    out.append(Component.translatableWithFallback("biome." + id.getNamespace() + "." + id.getPath().replace('/', '.'), entry));
            }
            return out;
        }

        /**
         * 客户端按玩家的温度单位显示；专用服务器（例如动作栏消息）没有客户端配置，用摄氏度。区间写成「-60 到 60 °C」，免得负号和连接号混在一起。
         * In the viewer's unit on a client; a dedicated server, which has no client settings, writes Celsius. A range
         * reads "-60 to 60 °C", so a minus sign never sits next to a dash.
         */
        private static Component temperature(String value) {
            boolean fahrenheit = FMLEnvironment.dist.isClient() && FHConfig.CLIENT.useFahrenheit.get();
            String unit = fahrenheit ? " °F" : " °C";
            int split = value.indexOf("..");
            if (split < 0) return Component.literal(number(value, fahrenheit, true) + unit);
            String min = value.substring(0, split), max = value.substring(split + 2);
            if (min.isEmpty()) return Component.literal("≤ " + number(max, fahrenheit, false) + unit);
            if (max.isEmpty()) return Component.literal("≥ " + number(min, fahrenheit, false) + unit);
            return Component.translatable("gui.frostedresearch.experiment.range", number(min, fahrenheit, false), number(max, fahrenheit, false))
                    .append(unit);
        }

        /**
         * A measured value keeps one decimal; a bound drops a zero decimal.
         */
        private static String number(String celsius, boolean fahrenheit, boolean measured) {
            double value;
            try {
                value = Double.parseDouble(celsius);
            } catch (NumberFormatException notNumber) {
                return celsius;
            }
            if (fahrenheit) value = value * 9 / 5 + 32;
            if (!measured && Math.abs(value - Math.rint(value)) < 0.05) return String.valueOf((long) Math.rint(value));
            return String.format(java.util.Locale.ROOT, "%.1f", value);
        }
    }

    public record Line(String key, List<Arg> args, boolean ok, Tier tier) {
        public Line {
            args = List.copyOf(args);
        }

        /**
         * A bench line: the benches, their materials and the products' room.
         */
        public Line(String key, List<Arg> args, boolean ok) {
            this(key, args, ok, Tier.BENCH);
        }

        /**
         * Whether this line colours the site box.
         */
        public boolean site() {
            return tier == Tier.BASE || tier == Tier.SPECIAL || tier == Tier.CREW;
        }

        /**
         * Whether this line, failing, pauses a running experiment: every site line and every bench line.
         */
        public boolean pauses() {
            return site() || tier == Tier.BENCH;
        }

        /**
         * 开工后这一行不满足是否让实验暂停：只看世界被改动的项（方块、生物、实验桌）。光照和温度只在开工时查；方框没加载的部分
         * 保持离开时的样子；研究员由运行计时器判断。
         * <p>
         * Whether this line, failing, pauses a started run: only what a change to the world fails, its blocks, creatures
         * and benches. Light and temperature are judged at the start only, an unloaded part of the box stays as it was
         * left, and researchers are judged by the run's clock.
         */
        public boolean pausesStarted() {
            if (tier == Tier.CREW || !pauses()) return false;
            return switch (key) {
                case "site.light", "site.temperature", "site.unloaded", "site.biome", "site.altitude" -> false;
                default -> true;
            };
        }

        /**
         * The line's text, {@code gui.frostedresearch.experiment.<key>} with its arguments.
         */
        public Component component() {
            return component(-1);
        }

        /**
         * The line's text for a screen at the given second: tag arguments cycle, see {@link Arg#component(int)}.
         */
        public Component component(int step) {
            return Component.translatable("gui.frostedresearch.experiment." + key, args.stream().map(arg -> arg.component(step)).toArray());
        }

        /** Whether any argument changes from second to second. */
        public boolean cycles() {
            return args.stream().anyMatch(Arg::cycles);
        }
    }

    public ExperimentReport {
        lines = List.copyOf(lines);
    }

    public boolean ok() {
        return lines.stream().allMatch(Line::ok);
    }

    public Tone tone() {
        return tone(lines);
    }

    public static Tone tone(List<Line> lines) {
        boolean warn = false;
        for (Line line : lines) {
            if (line.ok() || !line.site()) continue;
            if (line.tier() == Tier.BASE) return Tone.BAD;
            warn = true;
        }
        return warn ? Tone.WARN : Tone.GOOD;
    }

    public CompoundTag write() {
        ListTag list = new ListTag();
        for (Line line : lines) {
            CompoundTag tag = new CompoundTag();
            tag.putString("key", line.key());
            tag.putBoolean("ok", line.ok());
            tag.putString("tier", line.tier().name());
            ListTag args = new ListTag();
            for (Arg arg : line.args()) {
                CompoundTag value = new CompoundTag();
                value.putString("value", arg.value());
                if (arg.translate()) value.putBoolean("translate", true);
                if (!arg.tag().isEmpty()) value.putString("tag", arg.tag());
                args.add(value);
            }
            tag.put("args", args);
            list.add(tag);
        }
        CompoundTag tag = new CompoundTag();
        tag.put("lines", list);
        return tag;
    }

    public static ExperimentReport read(CompoundTag tag) {
        List<Line> lines = new ArrayList<>();
        for (Tag raw : tag.getList("lines", Tag.TAG_COMPOUND)) {
            CompoundTag line = (CompoundTag) raw;
            // Lines saved before the site rework used space.* keys; they are rebuilt by the next check.
            if (line.getString("key").startsWith("space.")) continue;
            List<Arg> args = new ArrayList<>();
            for (Tag value : line.getList("args", Tag.TAG_COMPOUND)) {
                CompoundTag arg = (CompoundTag) value;
                args.add(new Arg(arg.getString("value"), arg.getBoolean("translate"), arg.getString("tag")));
            }
            Tier tier;
            try {
                tier = Tier.valueOf(line.getString("tier"));
            } catch (IllegalArgumentException unknown) {
                // MATERIAL and OUTPUT lines of older saves; the next check rebuilds them as bench lines.
                tier = Tier.BENCH;
            }
            lines.add(new Line(line.getString("key"), args, line.getBoolean("ok"), tier));
        }
        return new ExperimentReport(lines);
    }
}
