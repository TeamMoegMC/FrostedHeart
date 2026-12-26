package com.teammoeg.frostedheart.content.plc;

import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.redstone.displayLink.*;
import com.simibubi.create.content.redstone.displayLink.source.DisplaySource;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTarget;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public final class PlcDisplay {
    private static final Direction[] PORTS = Direction.values();
    private static final DisplayTarget TARGET = new DisplayTarget() {
        @Override public DisplayTargetStats provideStats(DisplayLinkContext ctx) {
            return new DisplayTargetStats(PORTS.length, PlcFaces.WIDTH, this);
        }

        @Override public Component getLineOptionText(int row) {
            return Component.translatable("gui.frostedheart.plc.face." + Direction.from3DDataValue(row).getName());
        }

        @Override public void acceptText(int row, List<MutableComponent> lines, DisplayLinkContext ctx) {
            if (row >= 0 && row < PORTS.length && ctx.getTargetBlockEntity() instanceof Plc plc) {
                plc.faces.receive(PORTS[row], plain(lines), ctx.level().getGameTime());
                plc.setChanged();
            }
        }
    };

    private static final DisplaySource SOURCE = new DisplaySource() {
        @Override public Component getName() { return Component.translatable("gui.frostedheart.plc.display"); }
        @Override public List<MutableComponent> provideText(DisplayLinkContext ctx, DisplayTargetStats stats) {
            if (!(ctx.getSourceBlockEntity() instanceof Plc plc)) return List.of();
            Direction face = ctx.blockEntity().getDirection().getOpposite();
            String text = plc.faces.output(face, ctx.level().getGameTime());
            return Arrays.stream(text.split("\\n", -1)).limit(stats.maxRows()).map(Component::literal).toList();
        }
    };

    /** Refresh only the link reading this port, respecting Create's redstone lock. */
    static void refresh(Plc plc, Direction face) {
        var level = plc.getLevel();
        var pos = plc.getBlockPos().relative(face);
        if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof DisplayLinkBlockEntity link
                && link.getDirection() == face.getOpposite() && link.activeSource == SOURCE)
            link.tickSource();
    }

    public static void register() {
        AllDisplayBehaviours.assignBlock(AllDisplayBehaviours.register(FHMain.rl("plc_output"), SOURCE), FHBlocks.PLC.get());
        AllDisplayBehaviours.assignBlock(AllDisplayBehaviours.register(FHMain.rl("plc_input"), TARGET), FHBlocks.PLC.get());
    }

    private static String plain(List<MutableComponent> lines) {
        return PlcFaces.bounded(lines.stream().limit(PlcFaces.ROWS)
                .map(line -> line.getString(PlcFaces.WIDTH * 2)).collect(Collectors.joining("\n")));
    }

    /** Null means no source. Empty text is a valid local signal. */
    @javax.annotation.Nullable
    static String adjacent(Plc plc, Direction face) {
        var level = plc.getLevel();
        var pos = plc.getBlockPos().relative(face);
        if (!level.hasChunkAt(pos)) return null;
        if (level.getBlockEntity(pos) instanceof Plc other)
            return other.faces.output(face.getOpposite(), level.getGameTime());
        var sources = AllDisplayBehaviours.sourcesOf(level, pos);
        if (sources.isEmpty()) return null;
        // Create sources expect a link at the reader, facing away from the source.
        // Never place or tick this adapter, or transfer data back into the world.
        var state = AllBlocks.DISPLAY_LINK.getDefaultState().setValue(DisplayLinkBlock.FACING, face.getOpposite());
        var link = new DisplayLinkBlockEntity(AllBlockEntityTypes.DISPLAY_LINK.get(), plc.getBlockPos(), state);
        link.setLevel(level);
        link.activeSource = sources.get(0);
        link.activeTarget = TARGET;
        var ctx = new DisplayLinkContext(level, link);
        return plain(link.activeSource.provideText(ctx, TARGET.provideStats(ctx)));
    }
}
