package com.teammoeg.frostedheart.content.handheld.firearms.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponActions.Phase;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponSnapshot.ReloadView;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponMotion.Playback;
import com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Cue;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

/** Tests the shipped rigid tracks without a renderer or a graphics context. */
@GameTestHolder("frostedheart_firearm_greybox")
@PrefixGameTestTemplate(false)
public final class WeaponRigGameTests {
    @GameTest(template = "phase0a_empty")
    public static void authoredPointAndInterruptedPose(GameTestHelper helper) throws Exception {
        var document = shippedDocument();
        var clips = document.getAsJsonObject("clips");
        helper.assertTrue(!clips.has("exterior_study") && !clips.has("middle_turn") && !clips.has("parts_view"),
                "Study-only clips should stay outside the shipped rig");
        clips.addProperty("middle_turn", "frostedheart:fixtures/woodtrim/middle_turn.json");
        WeaponRig rig = new WeaponRig(document, id -> resource(id.getPath()));
        helper.assertTrue(java.util.Collections.disjoint(rig.clips.keySet(), Set.of("return_to_idle", "tail_flex", "pose_compare")),
                "Development clips must not load into the production rig");
        helper.assertTrue(rig.clips.keySet().containsAll(Set.of("cycle_magazine_empty",
                "reload_chamber_empty", "chamber_pose_empty", "chamber_pose_loaded", "reload_chamber_loaded")), "Expected production clips");
        int middle = Arrays.asList(rig.parts).indexOf("middle");
        var cycle = rig.clips.get("middle_turn");
        var mixer = new WeaponRig.Mixer();
        mixer.sample(rig, cycle, 0, 0);
        var matrix = new Matrix4f(mixer.sample(rig, cycle, .37F, 3)[middle]);
        var point = matrix.transformPosition(new Vector3f(.55F, .55F, .71F));
        // From the source editor's world matrix, independently converted into baked item coordinates.
        helper.assertTrue(point.distance(.52216344F, .59952519F, .71F) < .0001F, "Source landmark mismatch " + point);
        helper.assertTrue(mixer.sample(rig, null, 0, 3)[middle].equals(matrix, .00001F), "Cancel skipped its visible pose");
        var halfwayHome = new Matrix4f(mixer.sample(rig, null, 0, 4)[middle]);
        helper.assertTrue(mixer.sample(rig, cycle, .37F, 4)[middle].equals(halfwayHome, .00001F),
                "Interrupting the return must start from the visible pose");
        mixer.sample(rig, null, 0, 5);
        helper.assertTrue(mixer.sample(rig, null, 0, 7) == null, "Idle should use the single static mesh");
        helper.assertTrue(mixer.sample(rig, null, 0, 90) == null, "Settled idle must stay on the static mesh");
        helper.assertTrue(mixer.sample(rig, cycle, .37F, 90)[middle].equals(new Matrix4f(), .00001F),
                "Starting after idle must blend from the rest pose");
        mixer.reset();
        helper.assertTrue(mixer.sample(rig, null, 0, 1) == null, "Re-equipped item inherited the old clip");
        helper.succeed();
    }

    /** The same interpolation runs in the client. Defaults preserve the original rates exactly. */
    @GameTest(template = "phase0a_empty")
    public static void viewResponseUsesAuthoredTimes(GameTestHelper helper) {
        var motion = new ViewmodelMotion();
        var defaults = FirstPersonDisplay.read(new JsonObject()).response();
        motion.advance(defaults, true, 0);
        helper.assertTrue(motion.aimWeight(1) == .24F, "Default entry rate changed");
        for (int i = 0; i < 3; i++) motion.advance(defaults, true, 1);
        helper.assertTrue(motion.loweringWeight(1) == 1 && motion.aimWeight(1) == 0, "Lowered pose must mask aim");
        motion.advance(defaults, false, 0);
        helper.assertTrue(motion.loweringWeight(1) == .8F, "Default raise rate changed");
        motion.reset();
        var custom = FirstPersonDisplay.read(JsonParser.parseString("""
                {"aimInTicks":4, "aimOutTicks":2, "lowerTicks":2, "raiseTicks":0,
                 "recoveryTicks":5, "wallReach":0.75, "wallFullAt":0.25}
                """).getAsJsonObject()).response();
        for (int i = 0; i < 4; ++i) motion.advance(custom, true, 0);
        helper.assertTrue(motion.aimWeight(.5F) == .875F && motion.aimWeight(1) == 1, "Partial tick interpolation");
        motion.advance(custom, false, 1);
        helper.assertTrue(motion.aimWeight(1) == .25F && motion.loweringWeight(1) == .5F, "Combined exit and tuck");
        motion.advance(custom, false, 0);
        helper.assertTrue(motion.loweringWeight(1) == 0 && custom.wall().reach() == .75, "Custom return and wall reach");
        motion.recover(20, 40, custom.recoveryTicks());
        helper.assertTrue(motion.recovery(20, 42, .5F) == .5F && motion.recovery(20, 45, 0) == -1
                && motion.recovery(21, 42, 0) == -1, "Return escaped its time or owner");
        motion.reset();
        helper.assertTrue(motion.recovery(20, 42, .5F) == -1 && motion.aimWeight(0) == 0, "Lease reset leaked motion");
        var partial = FirstPersonDisplay.read(JsonParser.parseString("""
                {"wallReach":0.2, "wallFullAt":0.3, "aimInTicks":2, "lowerTicks":-1, "recoveryTicks":0}
                """).getAsJsonObject()).response();
        motion.recover(20, 50, partial.recoveryTicks());
        helper.assertTrue(partial.wall().equals(defaults.wall()) && partial.aimIn() == .5F
                && Math.abs(partial.lower() - defaults.lower()) < .00001F && motion.recovery(20, 50, 0) == -1,
                "One invalid parameter must not erase its neighbors");
        helper.succeed();
    }

    /** Display parameters affect both mesh alignment and the co-authored transition. */
    @GameTest(template = "phase0a_empty")
    public static void configuredFirstPersonPresentation(GameTestHelper helper) throws IOException {
        var json = JsonParser.parseString("""
                {"pivot":[0.25, 0.5, 0.75], "scale":3, "handReferenceScale":2,
                 "blendTicks":0}
                """).getAsJsonObject();
        var display = FirstPersonDisplay.read(json);
        var hand = new Matrix4f();
        helper.assertTrue(display.pivot().z() == .75F && display.handPositionScale() == 1.5F,
                "Placement lost its authored parameters");
        var document = shippedDocument();
        helper.assertTrue(!document.has("handFov"), "The shipped rig must use the original hand projection");
        var rig = new WeaponRig(document, id -> resource(id.getPath()));
        var clip = rig.clips.get("reload_chamber_empty");
        int channel = rig.channelIndex("fh_grip_main");
        float seconds = .8F;
        WeaponRig.samplePart(clip, channel, seconds, hand);
        var rigid = new WeaponRig.Mixer();
        helper.assertTrue(rigid.sample(rig, clip, seconds, 5, null, false, 1, display.blendTicks())[channel]
                .equals(hand, .00001F), "A zero-duration transition must sample the destination immediately");
        var composed = new com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Mixer();
        var views = com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.ClipSet.IDENTITY;
        float progress = seconds / clip.sourceSeconds();
        float immediate = composed.sample(views, Cue.REFILL, "", progress, progress, 5, 0, 1, clip.view(), display.blendTicks()).y();
        composed.reset();
        composed.sample(views, Cue.REFILL, "", progress, progress, 5, 0, 1, clip.view(), 4);
        float mixed = composed.sample(views, Cue.REFILL, "", progress, progress, 7, 0, 1, clip.view(), 4).y();
        helper.assertTrue(Math.abs(immediate) > .001F && Math.abs(mixed - .5F * immediate) < .00001F,
                "The co-authored view did not use the display transition duration");
        helper.succeed();
    }

    /** The head and body rotate together. The guide strip, ring and rear pieces share the slide at fixed orientations. */
    @GameTest(template = "phase0a_empty")
    public static void heldCycleTurnsBeforeItTravels(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        var clip = rig.clips.get("cycle_magazine_empty");
        var parts = Arrays.asList(rig.parts);
        int middle = parts.indexOf("middle");
        int head = parts.indexOf("head_shell");
        String[] slidingParts = {"ring_align", "tail_align", "tail_flex"};
        var matrix = new Matrix4f();
        var other = new Matrix4f();
        var identity = new Matrix4f();
        int receiver = parts.indexOf("body");
        var upright = new Matrix4f();
        var slide = new Matrix4f();
        WeaponRig.samplePart(clip, middle, .38710F, upright);
        var handle = upright.transformPosition(new Vector3f(.544856F, .550257F, .711648F));
        helper.assertTrue(Math.abs(handle.x - .5F) < .002F && handle.y > .59F,
                "The handle should be centered directly above the bolt before travel");
        for (int sample = 0; sample <= 200; sample++) {
            float t = sample / 200F;
            WeaponRig.samplePart(clip, middle, t, matrix);
            WeaponRig.samplePart(clip, head, t, other);
            helper.assertTrue(other.equals(matrix, .00002F), "Bolt head separated from the body at " + t);
            slide.translation(0, 0, matrix.m32());
            for (String part : slidingParts) {
                WeaponRig.samplePart(clip, parts.indexOf(part), t, other);
                helper.assertTrue(other.equals(slide, .00002F), part + " turned or lost the shared slide at " + t);
            }
            WeaponRig.samplePart(clip, receiver, t, other);
            helper.assertTrue(other.equals(identity, .00001F), "The receiver moved with the bolt at " + t);
            if (t <= .46452F || t >= .92903F) {
                helper.assertTrue(Math.abs(matrix.m32()) < .00001F, "Bolt traveled before opening or after seating at " + t);
            }
            if (t >= .38710F && t <= .92903F) {
                helper.assertTrue(Math.abs(matrix.m00() - upright.m00()) < .00001F
                                && Math.abs(matrix.m01() - upright.m01()) < .00001F,
                        "The bolt turned during the slide at " + t);
            }
        }
        WeaponRig.samplePart(clip, middle, .61935F, matrix);
        helper.assertTrue(matrix.m32() > .06F, "The prop must visibly travel while the hand is attached");
        helper.succeed();
    }

    /** Checks the visible contact for every render sample while the two hands have different roles. */
    @GameTest(template = "phase0a_empty")
    public static void editorPalmsTravelWithMesh(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        var clip = rig.clips.get("cycle_magazine_empty");
        int middle = Arrays.asList(rig.parts).indexOf("middle");
        var mixer = new WeaponRig.Mixer();
        var palm = new Matrix4f();
        mixer.sample(rig, clip, 0, 0);
        for (int sample = 0; sample <= 100; sample++) {
            float t = net.minecraft.util.Mth.lerp(sample / 100F, .23226F, 1.01935F);
            var pose = mixer.sample(rig, clip, t, 3 + t * 18);
            var contact = pose[middle].transformPosition(new Vector3f(.544856F, .550257F, .711648F));
            contact.sub(.5F, .483F, .835F).mul(2.8F);
            for (boolean leftPrimary : new boolean[] {false, true}) {
                helper.assertTrue(mixer.hand(leftPrimary, leftPrimary, palm), "Missing editor palm");
                helper.assertTrue(mixer.mountSkin(leftPrimary, leftPrimary, palm), "Missing authored skin contact frame");
                // Both configurations use the right arm on this contact. Its palm corner is the origin.
                // The narrower skin is three pixels wide. The distal palm occupies the last model texels.
                var grip = palm.invert().transformPosition(new Vector3f(contact)).mul(16);
                helper.assertTrue(grip.x > 0 && grip.x < 3 && grip.z > -4 && grip.z < 0
                                && grip.y < 0 && grip.y > -1.1F,
                        "Handle center left the distal palm at " + t + " / leftPrimary=" + leftPrimary + " / " + grip);
            }
        }
        helper.succeed();
    }

    /** The transient prop exists only within its authored window and refill returns to the held pose. */
    @GameTest(template = "phase0a_empty")
    public static void refillAndEjectionUseTheirAuthoredWindows(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        var cycle = rig.clips.get("cycle_magazine_empty");
        var refill = rig.clips.get("reload_chamber_empty");
        int cartridge = rig.channelIndex("refill_cartridge");
        var shell = new Matrix4f();
        helper.assertTrue(!refill.animates(rig.channelIndex("fx_shell")) && !cycle.animates(rig.channelIndex("refill_cartridge")),
                "The spent shell and intact cartridge belong to separate action clips");
        int shellChannel = rig.channelIndex("fx_shell");
        float hide = 1.35484F;
        helper.assertTrue(cycle.visible(shellChannel, 0) && cycle.visible(shellChannel, Math.nextDown(hide))
                        && !cycle.visible(shellChannel, hide) && !cycle.visible(shellChannel, cycle.timeAt(1)),
                "The authored shell visibility must switch exactly at its STEP key");
        WeaponRig.samplePart(cycle, shellChannel, .61935F, shell);
        helper.assertTrue(shell.determinant3x3() > .9F, "The shell did not keep its authored size");
        float pickup;
        try (var reader = resource("firearms/displays/bolt_action_rifle.json")) {
            var bindings = new WeaponClipBindings(rig, JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("clips"));
            pickup = bindings.resolve(Cue.REFILL, "reload.empty.insert").startSeconds();
        }
        helper.assertTrue(!refill.visible(cartridge, Math.nextDown(pickup)) && refill.visible(cartridge, pickup),
                "The round must appear at the pickup boundary on the first and repeat inserts");
        for (int frame = 0; frame <= 100; frame++) {
            float seconds = refill.timeAt(frame / 100F);
            WeaponRig.samplePart(refill, cartridge, seconds, shell);
            helper.assertTrue(refill.visible(cartridge, seconds) == (seconds >= pickup)
                            && Math.abs(shell.determinant3x3() - 1) < .002F,
                    "The pickup prop must stay rigid and visible from pickup through closing at " + seconds);
        }
        int middle = Arrays.asList(rig.parts).indexOf("middle");
        var bolt = new Matrix4f();
        WeaponRig.samplePart(refill, middle, refill.timeAt(.54F), bolt);
        helper.assertTrue(bolt.m32() > .06F, "Loading started before the opening was visible");
        WeaponRig.samplePart(refill, middle, refill.timeAt(1), bolt);
        helper.assertTrue(bolt.equals(new Matrix4f(), .00001F), "Refill did not return to the closed pose");
        checkReloadGrips(helper, rig, refill);
        helper.succeed();
    }

    private static void checkReloadGrips(GameTestHelper helper, WeaponRig rig, WeaponRig.Clip clip) {
        var mixer = new WeaponRig.Mixer();
        var hand = new Matrix4f();
        var body = new Matrix4f();
        var toBody = new Matrix4f();
        var palm = new Vector3f();
        int bodyChannel = rig.channelIndex("body");
        for (boolean leftPrimary : new boolean[]{false, true}) {
            mixer.reset();
            mixer.sample(rig, clip, 0, 0);
            mixer.sample(rig, clip, 0, 2);
            helper.assertTrue(mixer.hand(leftPrimary, !leftPrimary, hand), "Missing support wrist");
            var support = hand.getTranslation(new Vector3f());
            // The hand bind works in a scaled frame centered on the shared rear anchor.
            var rear = new Vector3f(.5F, .483F, .835F);
            for (int i = 1; i <= 100; i++) {
                float seconds = clip.timeAt(i / 100F);
                mixer.sample(rig, clip, seconds, i + 2);
                mixer.hand(leftPrimary, !leftPrimary, hand);
                WeaponRig.samplePart(clip, bodyChannel, seconds, body);
                hand.getTranslation(palm).div(2.8F).add(rear);
                toBody.set(body).invert().transformPosition(palm).sub(rear).mul(2.8F);
                helper.assertTrue(palm.distance(support) < .0001F, "Support wrist left the moving gun at " + seconds);
            }
        }
    }

    /** A manual shot animates the view and leaves the bolt seated until the next cycle input. */
    @GameTest(template = "phase0a_empty")
    public static void shotAndWaitingKeepTheClosedPose(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        try (var reader = resource("firearms/displays/bolt_action_rifle.json")) {
            var bindings = new WeaponClipBindings(rig, JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("clips"));
            for (Cue cue : new Cue[]{Cue.ACCEPTED, Cue.NEEDS_CYCLE, Cue.REST, Cue.AIM}) {
                helper.assertTrue(bindings.resolve(cue, "") == null, "Unexpected mechanical clip for " + cue);
            }
            helper.assertTrue(bindings.resolve(Cue.CYCLE, "") == rig.clips.get("cycle_magazine_empty"), "Authored cycle missing");
        }
        helper.succeed();
    }

    /** Authored slot overrides beat opening defaults, which beat the legacy fallback. */
    @GameTest(template = "phase0a_empty")
    public static void dataDrivenWeaponSlots(GameTestHelper helper) throws IOException {
        var base = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        var extras = new JsonObject();
        for (String id : new String[]{"field_rifle", "charge"}) {
            try (var reader = resource("firearms/displays/firearm_greybox_" + id + ".json")) {
                var definition = JsonParser.parseReader(reader).getAsJsonObject();
                definition.getAsJsonObject("extraClips").entrySet().forEach(e -> extras.add(e.getKey(), e.getValue()));
            }
        }
        var rig = new WeaponRig(base, extras, id -> resource(id.getPath()));
        helper.assertTrue(rig.clips.keySet().containsAll(Set.of("return_to_idle", "pose_compare", "tail_flex"))
                && !base.clips.containsKey("pose_compare")
                && base.clips.get("cycle_magazine_empty") == rig.clips.get("cycle_magazine_empty"),
                "Extra clips must be local to the display and reuse the original tracks");
        var slots = new JsonObject();
        slots.addProperty("reload", "reload_chamber_empty");
        slots.addProperty("reload.loaded", "cycle_magazine_empty");
        slots.addProperty("reload.loaded.finish", "return_to_idle");
        slots.addProperty("idle.empty", "pose_compare");
        var bindings = new WeaponClipBindings(rig, slots);
        helper.assertTrue(bindings.resolve(Cue.REFILL, "reload.loaded.start") == rig.clips.get("cycle_magazine_empty")
                && bindings.resolve(Cue.REFILL, "reload.loaded.finish") == rig.clips.get("return_to_idle")
                && bindings.resolve(Cue.REFILL, "reload.empty.start") == rig.clips.get("reload_chamber_empty")
                && bindings.resolve(Cue.REST, "idle.empty") == rig.clips.get("pose_compare"), "Gesture binding precedence differs");
        helper.succeed();
    }

    /** Continuing an empty reload keeps the open rig and starts with the authored reach. */
    @GameTest(template = "phase0a_empty")
    public static void emptyRefillContinuationStaysOpen(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        try (var reader = resource("firearms/displays/bolt_action_rifle.json")) {
            var slots = new WeaponClipBindings(rig, JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("clips"));
            var frame = new WeaponClipBindings.Sample();
            var stack = new ItemStack(FHItems.BOLT_ACTION_RIFLE.get());
            var playback = new Playback();
            var opening = slots.resolve(Cue.REFILL, "reload.empty.insert");
            float firstContact = opening.timeAt(1);
            var openPose = new Matrix4f();
            var sample = new Matrix4f();
            var body = new Matrix4f();
            int bodyChannel = rig.channelIndex("body");
            for (String part : new String[]{"middle", "head_shell", "tail_align", "ring_align", "tail_flex"}) {
                int channel = rig.channelIndex(part);
                WeaponRig.samplePart(opening, channel, firstContact, openPose);
                WeaponRig.samplePart(opening, bodyChannel, firstContact, body);
                body.invert().mul(openPose, openPose);
                var continuation = slots.resolve(Cue.REFILL, "reload.empty.insert");
                playback.update(1, Phase.REPLENISHING, 24, 24, 0);
                playback.setReload(new ReloadView(1, 2, 1, "reload.empty.insert", java.util.List.of(24), java.util.List.of("roundAccepted"), 2));
                slots.sample(Cue.REFILL, stack, playback, 24, 0, 0, frame);
                helper.assertTrue(frame.clip() == continuation && Math.abs(frame.seconds() - firstContact) < .0001F,
                        "The repeated window must preserve the contact frame");
                for (int subdivision = 0; subdivision <= 120; subdivision++) {
                    slots.sample(Cue.REFILL, stack, playback, subdivision / 5, (subdivision % 5) / 5F, 0, frame);
                    WeaponRig.samplePart(frame.clip(), channel, frame.seconds(), sample);
                    WeaponRig.samplePart(frame.clip(), bodyChannel, frame.seconds(), body);
                    body.invert().mul(sample, sample);
                    helper.assertTrue(openPose.equals(sample, .0001F), "Part moved relative to the receiver: " + part);
                }
            }
        }
        helper.succeed();
    }

    /** Both pose layers keep the last rendered pose on the first frame of a new reload segment. */
    @GameTest(template = "phase0a_empty")
    public static void reloadSegmentKeepsVisibleHands(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        try (var view = resource("animations/handheld/woodtrim_view.json");
             var display = resource("firearms/displays/bolt_action_rifle.json")) {
            var clips = parseView(view);
            var bindings = new WeaponClipBindings(rig, JsonParser.parseReader(display).getAsJsonObject().getAsJsonObject("clips"));
            var root = new com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Mixer();
            var rigPose = new WeaponRig.Mixer();
            var before = new Matrix4f();
            var after = new Matrix4f();
            String[] slots = {"reload.empty.insert", "reload.empty.insert", "reload.empty.finish"};
            for (int i = 1; i < slots.length; i++) {
                var previous = bindings.resolve(Cue.REFILL, slots[i - 1]);
                var next = bindings.resolve(Cue.REFILL, slots[i]);
                double edge = i * 24;
                root.sample(clips, Cue.REFILL, "", 0, previous.timeAt(0) / previous.sourceSeconds(), edge - 24, 0, i, previous.view());
                rigPose.sample(rig, previous, previous.timeAt(0), edge - 24, null, false, i, FirstPersonDisplay.DEFAULT_BLEND_TICKS);
                var oldView = root.sample(clips, Cue.REFILL, "", .84F, previous.timeAt(.84F) / previous.sourceSeconds(), edge - .3, 0, i, previous.view());
                float oldX = oldView.x(), oldPitch = oldView.pitch();
                rigPose.sample(rig, previous, previous.timeAt(.84F), edge - .3, null, false, i, FirstPersonDisplay.DEFAULT_BLEND_TICKS);
                helper.assertTrue(rigPose.hand(false, false, before), "Missing right wrist");

                var first = root.sample(clips, Cue.REFILL, "", .015F, next.timeAt(.015F) / next.sourceSeconds(), edge, 0, i + 1, next.view());
                rigPose.sample(rig, next, next.timeAt(.015F), edge, null, false, i + 1, FirstPersonDisplay.DEFAULT_BLEND_TICKS);
                helper.assertTrue(first.x() == oldX && first.pitch() == oldPitch
                                && rigPose.hand(false, false, after) && before.equals(after, .00001F),
                        "The gun root and wrist must both preserve the last visible frame: " + slots[i]);
                var halfway = root.sample(clips, Cue.REFILL, "", .06F, next.timeAt(.06F) / next.sourceSeconds(), edge + 1, 0, i + 1, next.view());
                helper.assertTrue(Math.abs(halfway.x() - oldX) > .00001F, "Expected a moving root pose during the blend");
            }
        }
        helper.succeed();
    }

    /** The same owner transfer stays at the same authored contact at two server speeds. */
    @GameTest(template = "phase0a_empty")
    public static void loadedRefillContactClock(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        var path = "/assets/frostedheart/firearms/displays/bolt_action_rifle.json";
        try (var stream = WeaponRigGameTests.class.getResourceAsStream(path)) {
            var display = JsonParser.parseReader(new InputStreamReader(java.util.Objects.requireNonNull(stream), StandardCharsets.UTF_8)).getAsJsonObject();
            var slots = new WeaponClipBindings(rig, display.getAsJsonObject("clips"));
            var clip = slots.resolve(Cue.REFILL, "reload.loaded.insert");
            int original = rig.channelIndex("refill_cartridge");
            int supply = rig.channelIndex("refill_supply_round");
            helper.assertTrue(clip.animates(original) && clip.animates(supply), "The recovered and supplied rounds need independent tracks");
            var stack = new ItemStack(FHItems.BOLT_ACTION_RIFLE.get());
            var frame = new WeaponClipBindings.Sample();
            var playback = new Playback();
            var unrelated = new net.minecraft.nbt.CompoundTag();
            unrelated.putString("action", "unrelated");
            unrelated.putFloat("actionProgress", .1F);
            for (int[] schedule : new int[][]{{36, 24}, {58, 17}}) {
                playback.update(1, Phase.REPLENISHING, schedule[0], schedule[0], 0);
                playback.setFields(unrelated, 0);
                playback.setReload(new ReloadView(1, 1, 1, "reload.loaded.insert", java.util.List.of(schedule[1]), java.util.List.of("roundAccepted"), 1));
                slots.sample(Cue.REFILL, stack, playback, schedule[1] - 1, .99F, .1F, frame);
                helper.assertTrue(frame.clip().visible(supply, frame.seconds()),
                        "The supplied round must reach its rest position as a rigid prop");
                slots.sample(Cue.REFILL, stack, playback, schedule[1], 0, .1F, frame);
                helper.assertTrue(frame.clip() == clip && frame.seconds() == 2.49F,
                        "Reload selection must own the commit frame even when a mechanism publishes another action");
                helper.assertTrue(frame.view() != null && frame.view() == clip.view() && Math.abs(frame.viewProgress() * clip.sourceSeconds() - frame.seconds()) < .0001F,
                        "The embedded view must consume the selected clip's source time");
                helper.assertTrue(frame.clip().visible(supply, frame.seconds()) && !frame.clip().visible(original, frame.seconds()),
                        "The commit frame must keep the new round, without bringing back the recovered round");
            }
            playback.update(1, Phase.REPLENISHING, 36, 36, 0);
            playback.setReload(new ReloadView(1, 2, 0, "reload.loaded.insert", java.util.List.of(24), java.util.List.of("roundAccepted"), 1));
            slots.sample(Cue.REFILL, stack, playback, 0, 0, 0, frame);
            helper.assertTrue(frame.clip() == slots.resolve(Cue.REFILL, "reload.loaded.insert") && Math.abs(frame.seconds() - 1.831F) < .0001F,
                    "A follow-up round restarted the opening view");
            float repeat = frame.seconds();
            helper.assertTrue(!clip.visible(supply, repeat) && clip.visible(original, repeat),
                    "A consecutive insert must retain the top round until the next hand prop appears");
            var current = new Matrix4f();
            var incoming = new Matrix4f();
            var receiver = new Matrix4f();
            int receiverChannel = rig.channelIndex("body");
            float contact = clip.timeAt(1);
            WeaponRig.samplePart(clip, supply, contact, incoming);
            WeaponRig.samplePart(clip, receiverChannel, contact, receiver);
            var seatedInReceiver = new Matrix4f(receiver).invert().mul(incoming);
            WeaponRig.samplePart(clip, original, repeat, current);
            WeaponRig.samplePart(clip, receiverChannel, repeat, receiver);
            helper.assertTrue(receiver.invert().mul(current).equals(seatedInReceiver, .00001F),
                    "The top round moved relative to the receiver across consecutive inserts");
            for (String slot : new String[]{"reload.loaded.finish", "reload.loaded.abort.loaded"}) {
                var closing = slots.resolve(Cue.REFILL, slot);
                float start = closing.startSeconds();
                WeaponRig.samplePart(closing, supply, start, current);
                helper.assertTrue(start == contact && current.equals(incoming, .000001F)
                                && closing.visible(supply, start) && !closing.visible(original, start),
                        "Closing must start at the last accepted round's pose for " + slot);
                float beforePush = start + .05F;
                WeaponRig.samplePart(closing, supply, beforePush, current);
                WeaponRig.samplePart(closing, receiverChannel, beforePush, receiver);
                helper.assertTrue(closing.visible(supply, beforePush)
                                && receiver.invert().mul(current).equals(seatedInReceiver, .00001F),
                        "The round moved in the receiver before the closing push for " + slot);
            }
            var closing = slots.resolve(Cue.REFILL, "reload.loaded.finish");
            int boltHead = rig.channelIndex("head_shell");
            var headStart = new Vector3f();
            var headTravel = new Vector3f();
            var roundTravel = new Vector3f();
            WeaponRig.samplePart(closing, receiverChannel, 2.545F, receiver);
            WeaponRig.samplePart(closing, boltHead, 2.545F, current);
            receiver.invert().mul(current, current).getTranslation(headStart);
            WeaponRig.samplePart(closing, receiverChannel, 2.62F, receiver);
            receiver.invert();
            WeaponRig.samplePart(closing, boltHead, 2.62F, current);
            receiver.mul(current, current).getTranslation(headTravel).sub(headStart);
            WeaponRig.samplePart(closing, supply, 2.62F, current);
            receiver.mul(current, current).getTranslation(roundTravel)
                    .sub(seatedInReceiver.m30(), seatedInReceiver.m31(), seatedInReceiver.m32());
            helper.assertTrue(Math.abs(headTravel.z) > .01F && Math.abs(headTravel.z - roundTravel.z) < .00001F
                            && Math.abs(roundTravel.x) < .00001F && roundTravel.y > 0,
                    "The round must advance with the bolt head while rising from the shared pickup pose");
            var idle = slots.resolve(Cue.REST, "idle.loaded");
            var seated = new Vector3f(.505F, .5009375F, .828125F);
            WeaponRig.samplePart(idle, rig.channelIndex("refill_cartridge"), idle.timeAt(1), current);
            current.transformPosition(seated);
            helper.assertTrue(seated.distance(.5F, .5544822F, .5898472F) < .00001F,
                    "The baked cartridge center drifted from its authored chamber center " + seated);
        }
        helper.succeed();
    }

    /** Both openings use one insert interval across iterations, and wait for confirmed contact. */
    @GameTest(template = "phase0a_empty")
    public static void reloadInsertCadence(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        try (var reader = resource("firearms/displays/bolt_action_rifle.json")) {
            var slots = new WeaponClipBindings(rig, JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("clips"));
            var stack = new ItemStack(FHItems.BOLT_ACTION_RIFLE.get());
            var sample = new WeaponClipBindings.Sample();
            var playback = new Playback();
            for (String state : new String[]{"empty", "loaded"}) {
                String slot = "reload." + state;
                var start = slots.resolve(Cue.REFILL, slot + ".start");
                var insert = slots.resolve(Cue.REFILL, slot + ".insert");
                var finish = slots.resolve(Cue.REFILL, slot + ".finish");
                helper.assertTrue(start.timeAt(1) == insert.timeAt(0) && insert.timeAt(1) == finish.timeAt(0),
                        "Authored windows are contiguous for " + state);
                for (int duration : new int[]{7, 13, 19}) {
                    playback.update(1, Phase.REPLENISHING, duration, duration, 0);
                    for (int iteration = 1; iteration <= 2; iteration++) {
                        playback.setReload(new ReloadView(1, iteration, 0, slot + ".insert", java.util.List.of(duration), java.util.List.of("roundAccepted"), iteration - 1));
                        slots.sample(Cue.REFILL, stack,  playback, 0, 0, 0, sample);
                        helper.assertTrue(sample.seconds() == insert.timeAt(0), "Each iteration starts from the same authored frame");
                        slots.sample(Cue.REFILL, stack, playback, duration + 2, 0, 0, sample);
                        helper.assertTrue(sample.seconds() < insert.timeAt(1), "An unconfirmed marker must not hide the incoming prop");
                        playback.setReload(new ReloadView(1, iteration, 1, slot + ".insert", java.util.List.of(duration), java.util.List.of("roundAccepted"), iteration));
                        slots.sample(Cue.REFILL, stack, playback, duration, 0, 0, sample);
                        helper.assertTrue(sample.seconds() == insert.timeAt(1), "Confirmation selects the exact contact frame");
                    }
                }
                playback.setReload(new ReloadView(1, 3, 0, slot + ".abort", java.util.List.of(), java.util.List.of(), 0));
                slots.sample(Cue.REFILL, stack, playback, 0, 0, 0, sample);
                helper.assertTrue(sample.restingView() && sample.clip() == null, "Empty recovery target should have no reload props");
                helper.assertTrue(slots.resolve(Cue.REFILL, slot + ".abort.loaded").timeAt(1) == finish.timeAt(1),
                        "A committed round uses the closing animation on recovery");
            }
        }
        helper.succeed();
    }

    /** Replay 16 offset timelines for 120 frames. Each view must match its own clip and retain its arrays. */
    @GameTest(template = "phase0a_empty")
    public static void observerAnimationIsolation(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        var tracked = new TrackedWeapons();
        var ids = new java.util.UUID[16];
        var poses = new Matrix4f[ids.length][];
        var expected = new Matrix4f();
        for (int actor = 0; actor < ids.length; actor++) {
            ids[actor] = java.util.UUID.randomUUID();
            var motion = tracked.accept(actor, ids[actor], actor + 1, 1, Phase.REPLENISHING, 0);
            motion.update(actor + 1, Phase.REPLENISHING, 80 - actor, 80, 0);
        }
        for (int frame = 0; frame < 120; frame++) {
            for (int actor = 0; actor < ids.length; actor++) {
                var view = tracked.view(ids[actor]);
                var clip = rig.clips.get(actor % 2 == 0 ? "reload_chamber_empty" : "reload_chamber_loaded");
                float time = clip.timeAt(view.motion.progress(frame / 2, frame % 2 * .5F));
                var current = view.frame().mixer.sample(rig, clip, time, frame * .5);
                if (frame == 0) poses[actor] = current;
                helper.assertTrue(current == poses[actor] && (actor == 0 || current != poses[actor - 1]),
                        "Observer lost its own pose storage");
            }
            if (frame < 4) continue; // Two ticks of entry blending.
            for (int actor = 0; actor < ids.length; actor++) {
                var clip = rig.clips.get(actor % 2 == 0 ? "reload_chamber_empty" : "reload_chamber_loaded");
                float time = clip.timeAt((frame * .5F + actor) / 80);
                for (int channel = 0; channel < rig.channelCount(); channel++) {
                    WeaponRig.samplePart(clip, channel, time, expected);
                    helper.assertTrue(poses[actor][channel].equals(expected, .0001F),
                            "Another timeline changed the sampled pose");
                }
            }
        }
        tracked.clear();
        for (var id : ids) helper.assertTrue(tracked.view(id) == null, "Observer survived world exit");
        helper.succeed();
    }

    /** Observer frames follow the equipment lease, including transfers with delayed packets. */
    @GameTest(template = "phase0a_empty")
    public static void transferredStackRetainsNewHolder(GameTestHelper helper) {
        var tracked = new TrackedWeapons();
        var stack = java.util.UUID.randomUUID();
        var ready = com.teammoeg.frostedheart.content.handheld.firearms.WeaponActions.Phase.READY;
        var unbound = com.teammoeg.frostedheart.content.handheld.firearms.WeaponActions.Phase.UNBOUND;
        tracked.accept(1, stack, 10, 1, ready, 1).update(10, ready, 0, 0, 1);
        var first = tracked.view(stack);
        var firstFrame = first.frame();
        tracked.accept(1, stack, 10, 2, ready, 2);
        helper.assertTrue(first.frame() == firstFrame, "Same session replaced its observer frame");
        tracked.accept(1, stack, 10, 3, unbound, 3);
        helper.assertTrue(tracked.view(stack) == null && first.frame() != firstFrame, "Unbind retained the old frame");

        var next = tracked.accept(2, stack, 11, 1, ready, 4);
        next.update(11, ready, 0, 0, 4);
        var second = tracked.view(stack);
        var secondFrame = second.frame();
        tracked.leave(1, 5);
        helper.assertTrue(tracked.view(stack) == second && next.isBound() && second.frame() == secondFrame,
                "Previous holder erased the new holder's playback or pose");

        // A new holder can also arrive before the old UNBOUND packet.
        var newer = tracked.accept(3, stack, 12, 1, ready, 6);
        newer.update(12, ready, 0, 0, 6);
        var third = tracked.view(stack);
        var thirdFrame = third.frame();
        helper.assertTrue(!next.isBound() && second.frame() != secondFrame && thirdFrame != secondFrame
                        && tracked.accept(2, stack, 11, 2, ready, 7) == null,
                "Displaced lease retained its frame or reclaimed the item");
        tracked.accept(2, stack, 11, 3, unbound, 8);
        tracked.leave(2, 9);
        helper.assertTrue(tracked.view(stack) == third && third.frame() == thirdFrame, "Late cleanup erased the new pose");

        tracked.accept(3, stack, 13, 1, ready, 10).update(13, ready, 0, 0, 10);
        var rebound = tracked.view(stack).frame();
        helper.assertTrue(rebound != thirdFrame, "A new session inherited the old pose");
        tracked.clear();
        helper.assertTrue(tracked.view(stack) == null && third.frame() != rebound, "World exit retained an observer frame");
        helper.succeed();
    }

    /** Equipment and playback arrive independently, so a holder lookup must still verify the item. */
    @GameTest(template = "phase0a_empty")
    public static void holderPoseFollowsEquippedItem(GameTestHelper helper) {
        var tracked = new TrackedWeapons();
        var original = new net.minecraft.world.item.ItemStack(com.teammoeg.frostedheart.bootstrap.common.FHItems.BOLT_ACTION_RIFLE.get());
        var sameModel = original.copy();
        var id = java.util.UUID.fromString("89abcdef-fedc-ba98-87c5-4321abcdef01");
        var otherId = new java.util.UUID(id.getMostSignificantBits(), id.getLeastSignificantBits() ^ 1);
        var phase = com.teammoeg.frostedheart.content.handheld.firearms.WeaponActions.Phase.REPLENISHING;
        int previous = 501, current = 502;
        var motion = tracked.accept(previous, id, 10, 1, phase, 0);
        motion.update(10, phase, 12, 12, 0);
        helper.assertTrue(tracked.getHeld(previous, original) == null, "Equipment without the synchronized ID must use its base pose");
        var state = original.getOrCreateTagElement("frostedheart:firearm_greybox");
        state.putUUID("id", id);
        sameModel.getOrCreateTagElement("frostedheart:firearm_greybox").putUUID("id", otherId);
        helper.assertTrue(tracked.getHeld(previous, original.copy()) == motion && tracked.getHeld(previous, sameModel) == null,
                "The hold state must match the item identity, including copies made by equipment sync");
        state.putIntArray("id", new int[]{1, 2, 3});
        helper.assertTrue(tracked.getHeld(previous, original) == null, "Incomplete identity cannot match an active session");
        state.putUUID("id", id);
        var next = tracked.accept(current, id, 11, 1, phase, 1);
        next.update(11, phase, 12, 12, 1);
        tracked.leave(previous, 2);
        helper.assertTrue(tracked.getHeld(previous, original) == null && tracked.getHeld(current, original) == next
                && tracked.view(id).motion == next, "The pose and item paths must both follow the new holder");
        helper.succeed();
    }

    /** The calibrated model eye reproduces the editor ADS endpoint and accounts for model scale. */
    @GameTest(template = "phase0a_empty")
    public static void sightAnchorFollowsModelScale(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        var anchor = rig.sights.get("iron");
        var pivot = new Vector3f(.5F, .483F, .835F);
        var position = new Vector3f();
        var rotation = new org.joml.Quaternionf();
        anchor.solve((Matrix4f) null, 2.8F, pivot, rotation, position);
        var shifted = new Vector3f();
        var offset = rotation.transform(new Vector3f(-.56F, 0, 0));
        var expected = new Vector3f(position).mul(2).add(offset);
        anchor.solve(new Matrix4f().translation(.1F, 0, 0), 5.6F, pivot, rotation, shifted);
        helper.assertTrue(shifted.distance(expected) < 1e-5F, "Sight ignored scale or moving bone");
        helper.succeed();
    }

    /** File parse errors, bad bone tracks, and bad layer masks have distinct failure scopes. */
    @GameTest(template = "phase0a_empty")
    public static void assetFailureScope(GameTestHelper helper) throws IOException {
        var doc = shippedDocument();
        var refs = doc.getAsJsonObject("clips");
        refs.addProperty("unreadable", "frostedheart:broken.json");
        refs.add("damaged", JsonParser.parseString("""
                {"seconds":1,"tracks":{"middle":[],"body":[[0,1,0,0,0,1,0,0,0,1,0,0,0]]}}
                """));
        var rig = new WeaponRig(doc, id -> id.getPath().equals("broken.json") ? new java.io.StringReader("{") : resource(id.getPath()));
        helper.assertTrue(rig.clips.containsKey("cycle_magazine_empty") && !rig.clips.containsKey("unreadable")
                && rig.clips.get("damaged").animates(rig.channelIndex("body"))
                && !rig.clips.get("damaged").animates(rig.channelIndex("middle")), "Rigid fault leaked across a clip or channel");
        var layers = new WeaponLayers(rig, JsonParser.parseString("""
                [{"clip":"cycle_magazine_empty","time":0.52,"weight":1,"bones":["absent"]},
                 {"clip":"cycle_magazine_empty","time":0.52,"weight":0.5,"bones":["middle"]}]
                """).getAsJsonArray());
        var frame = new WeaponLayers.Frame();
        helper.assertTrue(frame.update(layers, null, null, null, 0, 0), "Sibling layer was lost");
        var source = new Matrix4f();
        var mixed = new Matrix4f();
        int middle = rig.channelIndex("middle");
        var clip = rig.clips.get("cycle_magazine_empty");
        WeaponRig.samplePart(clip, middle, clip.timeAt(.52F), source);
        frame.apply(middle, mixed);
        helper.assertTrue(Math.abs(mixed.m32() - source.m32() * .5F) < .00001F
                && !source.equals(mixed, .00001F), "Layer weight and sample time must be independent");
        helper.succeed();
    }

    /** A named action and a built-in role share identical authored interpolation. */
    @GameTest(template = "phase0a_empty")
    public static void renamedTrackSamplesIdentically(GameTestHelper helper) {
        var json = """
                {"aim":[{"t":0,"x":1},{"t":1,"x":5}], "vent":[{"t":0,"x":1},{"t":1,"x":5}]}
                """;
        var clips = parseView(new java.io.StringReader(json));
        var mixer = new com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Mixer();
        mixer.sample(clips, Cue.AIM, 0, 0);
        float original = mixer.sample(clips, Cue.AIM, .23F, 2).x();
        mixer.sample(clips, Cue.REST, "vent", 0, 2, 0);
        helper.assertTrue(mixer.sample(clips, Cue.REST, "vent", .23F, 4, 0).x() == original,
                "Named action changed interpolation");
        helper.succeed();
    }

    /** A malformed action cannot discard adjacent poses; a static track holds its only key. */
    @GameTest(template = "phase0a_empty")
    public static void independentViewTracks(GameTestHelper helper) {
        var json = """
                {"rest":[{"t":0,"x":0.25}], "aim":[{"t":0},{"t":1,"x":0.75}],
                 "refill":[{"t":0},{"t":0.6},{"t":0.5},{"t":1}], "inspect":"broken"}
                """;
        var clips = parseView(new java.io.StringReader(json));
        var mixer = new com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Mixer();
        mixer.sample(clips, Cue.REST, 0, 0);
        helper.assertTrue(mixer.sample(clips, Cue.REST, .7F, 2).x() == .25F, "Static rest pose was lost");
        mixer.sample(clips, Cue.AIM, 0, 2);
        helper.assertTrue(mixer.sample(clips, Cue.AIM, 1, 4).x() == .75F, "Refill erased the aim endpoint");
        mixer.sample(clips, Cue.REFILL, 0, 4);
        helper.assertTrue(mixer.sample(clips, Cue.REFILL, .5F, 6).x() == 0, "Malformed refill did not fall back");
        helper.succeed();
    }

    /** Invalid variants must leave the authored default and its contact time available. */
    @GameTest(template = "phase0a_empty")
    public static void brokenBindingKeepsDefault(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        var slots = JsonParser.parseString("""
                {"reload":{"clip":"reload_chamber_empty","markers":[{"event":"roundAccepted","seconds":1.26}]},"reload.magazine.drop":"absent",
                 "reload.loaded":{"clip":"cycle_magazine_empty","requires":["refill_supply_round"]}}
                """).getAsJsonObject();
        var bindings = new WeaponClipBindings(rig, slots);
        helper.assertTrue(bindings.resolve(Cue.REFILL, "reload.loaded") == rig.clips.get("reload_chamber_empty"), "Broken contact group stayed bound");
        var step = new com.teammoeg.frostedheart.content.handheld.firearms.WeaponSnapshot.ReloadView(
                1, 1, 1, "reload.magazine.drop", java.util.List.of(10), java.util.List.of("roundAccepted"), 1);
        var playback = new Playback();
        playback.update(1, Phase.REPLENISHING, 20, 20, 0);
        playback.setReload(step);
        var frame = new WeaponClipBindings.Sample();
        bindings.sample(Cue.REFILL, new ItemStack(FHItems.BOLT_ACTION_RIFLE.get()), playback, 10, 0, 0, frame);
        helper.assertTrue(frame.clip() == rig.clips.get("reload_chamber_empty")
                && frame.seconds() == 1.26F, "Fallback clip and marker diverged");
        helper.succeed();
    }

    /** The full shipped view file must load. A long reload track cannot erase the sight picture. */
    @GameTest(template = "phase0a_empty")
    public static void authoredAimSurvivesFullViewLoad(GameTestHelper helper) throws IOException {
        var path = "/assets/frostedheart/animations/handheld/woodtrim_view.json";
        try (var stream = WeaponRigGameTests.class.getResourceAsStream(path);
                var reader = new InputStreamReader(java.util.Objects.requireNonNull(stream), StandardCharsets.UTF_8)) {
            var clips = parseView(reader);
            var mixer = new com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Mixer();
            mixer.sample(clips, Cue.AIM, 1, 0);
            var aim = mixer.sample(clips, Cue.AIM, 1, 2);
            var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
            var expectedPosition = new Vector3f();
            var expectedRotation = new org.joml.Quaternionf();
            rig.sights.get("iron").solve((Matrix4f) null, 2.8F, new Vector3f(.5F, .483F, .835F), expectedRotation, expectedPosition);
            var hip = rig.hip;
            var aimRotation = new org.joml.Quaternionf().rotationYXZ(
                    (hip.yaw() + aim.yaw()) * net.minecraft.util.Mth.DEG_TO_RAD,
                    (hip.pitch() + aim.pitch()) * net.minecraft.util.Mth.DEG_TO_RAD,
                    (hip.roll() + aim.roll()) * net.minecraft.util.Mth.DEG_TO_RAD);
            helper.assertTrue(expectedPosition.distance(hip.x() + aim.x(), hip.y() + aim.y(), hip.z() + aim.z()) < .00001F
                            && Math.abs(aimRotation.dot(expectedRotation)) > .999999F,
                    "The editor ADS endpoint and the authored sight must agree");
            var load = rig.clips.get("reload_chamber_empty");
            try (var reloadReader = resource("animations/handheld/woodtrim/reload_chamber_empty.json")) {
                var keys = JsonParser.parseReader(reloadReader).getAsJsonObject().getAsJsonArray("view");
                helper.assertTrue(keys.size() > 1, "The native reload view was lost during export");
                var key = keys.get(0).getAsJsonObject();
                for (var entry : keys) {
                    var candidate = entry.getAsJsonObject();
                    if (Math.abs(candidate.get("y").getAsFloat()) > Math.abs(key.get("y").getAsFloat())) key = candidate;
                }
                float reloadProgress = key.get("t").getAsFloat();
                float authoredY = key.get("y").getAsFloat();
                helper.assertTrue(Math.abs(authoredY) > .001F, "The native reload view has no vertical motion");
                mixer.sample(clips, Cue.REFILL, "", reloadProgress, reloadProgress, 3, 0, 1, load.view());
                var reload = mixer.sample(clips, Cue.REFILL, "", reloadProgress, reloadProgress, 5, 0, 1, load.view());
                helper.assertTrue(Math.abs(reload.y() - authoredY) < .0001F,
                        "The embedded reload view did not reach the mixer");
            }
            mixer.sample(clips, Cue.REST, 0, 6);
            var rest = mixer.sample(clips, Cue.REST, 0, 8);
            helper.assertTrue(rest.x() == 0 && rest.y() == 0 && rest.z() == 0, "Releasing aim must return the view to rest");
        }
        helper.succeed();
    }

    /** The viewmodel moves back before it reaches peak pitch, then settles onto its original pose. */
    @GameTest(template = "phase0a_empty")
    public static void shotDepthLeadsPitch(GameTestHelper helper) throws IOException {
        try (var reader = resource("animations/handheld/woodtrim_view.json")) {
            var clips = parseView(reader);
            var mixer = new com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Mixer();
            mixer.sample(clips, Cue.REST, 0, 0);
            var shot = mixer.sample(clips, Cue.ACCEPTED, .1F, 1, 0);
            float earlyDepth = shot.z(), earlyPitch = shot.pitch();
            var crest = mixer.sample(clips, Cue.ACCEPTED, .32F, 1.88, 0);
            helper.assertTrue(earlyDepth > crest.z() && earlyPitch > 0 && earlyPitch < crest.pitch(),
                    "The initial depth impulse and the later pitch peak must both be readable");
            var end = mixer.sample(clips, Cue.ACCEPTED, 1, 5, 0);
            helper.assertTrue(Math.abs(end.z()) < 1e-5F && Math.abs(end.pitch()) < 1e-5F,
                    "The shot must settle at the authored hold");
        }
        helper.succeed();
    }

    /** WoodTrim keeps the current hold or aim on an invalid input. */
    @GameTest(template = "phase0a_empty")
    public static void woodTrimHasNoRefusalJolt(GameTestHelper helper) throws IOException {
        try (var reader = resource("animations/handheld/woodtrim_view.json")) {
            var clips = parseView(reader);
            helper.assertTrue(!clips.has("refused") && clips.has("accepted") && clips.has("aim"),
                    "A refusal must leave WoodTrim steady while valid shots and aiming retain their tracks");
        }
        helper.succeed();
    }

    /** Check the actual shipped clip pair across a right-click interruption and a second interruption. */
    @GameTest(template = "phase0a_empty")
    public static void inspectionReturnKeepsVisibleProp(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        var display = resource("firearms/displays/bolt_action_rifle.json");
        try (display) {
            var json = JsonParser.parseReader(display).getAsJsonObject();
            var bindings = new WeaponClipBindings(rig, json.getAsJsonObject("clips"));
            var inspect = bindings.resolve(Cue.INSPECT, "inspect.loaded");
            var empty = bindings.resolve(Cue.INSPECT, "inspect.empty");
            var rest = bindings.resolve(Cue.REST, "idle.loaded");
            int prop = rig.channelIndex("refill_cartridge");
            int reference = rig.channelIndex("head_shell");
            boolean[] props = new boolean[rig.parts.length];
            props[prop] = true;
            var home = new Matrix4f();
            WeaponRig.samplePart(rest, prop, 0, home);
            for (float progress : new float[]{.5F, .75F, 1F}) {
                var mixer = new WeaponRig.Mixer();
                float at = inspect.timeAt(progress);
                var start = new Matrix4f(mixer.sample(rig, inspect, at, 0, props, false, 0, 2)[prop]);
                mixer.sample(rig, inspect, at, 3, props, false, 0, 2);
                for (int i = 0; i <= 8; i++) {
                    var pose = mixer.sample(rig, rest, 0, 4 + i * .25, props, false, 0, 2);
                    float offset = pose[prop].m32() - home.m32();
                    helper.assertTrue(Math.abs(offset - pose[reference].m32()) < .000002F, "Prop desynchronized at " + i);
                    if (i == 0) helper.assertTrue(pose[prop].equals(start, .000002F), "Jump on aim");
                    if (i == 8) helper.assertTrue(pose[prop].equals(home, .000002F), "Idle drift");
                }
                mixer.sample(rig, inspect, at, 7, props, false, 0, 2);
                var halfway = new Matrix4f(mixer.sample(rig, inspect, at, 8, props, false, 0, 2)[prop]);
                helper.assertTrue(mixer.sample(rig, rest, 0, 8, props, false, 0, 2)[prop].equals(halfway, .000002F),
                        "Interrupted transition lost the previous rendered pose");
                mixer.sample(rig, empty, at, 9, props, false, 0, 2);
                helper.assertTrue(mixer.sample(rig, inspect, at, 10, props, false, 0, 2)[prop].equals(start, .000002F),
                        "Newly visible prop interpolated from empty space");
                helper.assertTrue(mixer.sample(rig, rest, 0, 11, props, false, 1, 2)[prop].equals(home, .000002F),
                        "Reused prop inherited a previous segment");
            }
        }
        helper.succeed();
    }

    /** The shipped inspection variants share the reading window and gun pose while showing the actual chamber. */
    @GameTest(template = "phase0a_empty")
    public static void inspectRoundInReadingWindow(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        String path = "/assets/frostedheart/firearms/displays/bolt_action_rifle.json";
        try (var stream = WeaponRigGameTests.class.getResourceAsStream(path)) {
            var display = JsonParser.parseReader(new InputStreamReader(java.util.Objects.requireNonNull(stream), StandardCharsets.UTF_8)).getAsJsonObject();
            var bindings = new WeaponClipBindings(rig, display.getAsJsonObject("clips"));
            var idleLoaded = bindings.resolve(Cue.REST, "idle.loaded");
            helper.assertTrue(idleLoaded != null && idleLoaded.animates(rig.channelIndex("refill_cartridge")), "Loaded idle lost the chamber round");
            helper.assertTrue(bindings.resolve(Cue.REST, "idle.empty") == null, "Empty idle drew a round");
            var chamber = new Matrix4f();
            WeaponRig.samplePart(idleLoaded, rig.channelIndex("refill_cartridge"), idleLoaded.timeAt(1), chamber);
            var terminal = new Matrix4f();
            for (String slot : new String[]{"reload.empty.finish", "reload.loaded.finish"}) {
                var closing = bindings.resolve(Cue.REFILL, slot);
                int closingRound = rig.channelIndex(slot.equals("reload.loaded.finish") ? "refill_supply_round" : "refill_cartridge");
                float terminalTime = closing.timeAt(1);
                WeaponRig.samplePart(closing, closingRound, terminalTime, terminal);
                helper.assertTrue(closing.visible(closingRound, terminalTime) && terminal.equals(chamber, .000001F),
                        "Chamber round jumped at the end of " + slot);
            }
            var loaded = bindings.resolve(Cue.INSPECT, "inspect.loaded");
            var empty = bindings.resolve(Cue.INSPECT, "inspect.empty");
            helper.assertTrue(loaded != empty && loaded.animates(rig.channelIndex("refill_cartridge")) && !empty.animates(rig.channelIndex("refill_cartridge")), "Chamber prop selection");
            helper.assertTrue(!loaded.animates(rig.channelIndex("fx_shell")) && !empty.animates(rig.channelIndex("fx_shell")), "Inspection displayed a spent case");
            helper.assertTrue(loaded == rig.clips.get("inspect_chamber_loaded"), "Inspection still uses the exterior study");
            for (int channel = 0; channel < rig.channelCount(); channel++) {
                if (channel != rig.channelIndex("refill_cartridge")) {
                    helper.assertTrue(loaded.tracks()[channel] == empty.tracks()[channel],
                            "Inspection variants should share every track except the intact round");
                }
            }
            var bolt = new Matrix4f();
            var round = new Matrix4f();
            var travel = new Vector3f();
            int boltHead = rig.channelIndex("head_shell");
            var cycle = bindings.resolve(Cue.CYCLE, "cycle");
            float ejection = .61935F;
            WeaponRig.samplePart(cycle, boltHead, ejection, bolt);
            float ejectionTravel = bolt.m32();
            helper.assertTrue(cycle.visible(rig.channelIndex("fx_shell"), ejection) && ejectionTravel > 0,
                    "Cycle must show the outgoing case during rearward travel");
            WeaponRig.samplePart(loaded, rig.channelIndex("refill_cartridge"), loaded.timeAt(0), round);
            helper.assertTrue(round.equals(chamber, 1e-6f), "Inspection must start at the loaded idle chamber position");
            for (int frame = 0; frame <= 100; frame++) {
                float progress = frame / 100f;
                float time = loaded.timeAt(progress);
                helper.assertTrue(time == empty.timeAt(progress), "Reading window differs between states");
                WeaponRig.samplePart(loaded, boltHead, time, bolt);
                WeaponRig.samplePart(loaded, rig.channelIndex("refill_cartridge"), time, round);
                // The gun's axis is shared by the animated bolt and the intact round.
                travel.set(round.m30() - chamber.m30(), round.m31() - chamber.m31(), round.m32() - chamber.m32());
                helper.assertTrue(Math.abs(travel.z - bolt.m32()) < 2e-6f
                                && Math.abs(travel.x) < 2e-6f && Math.abs(travel.y) < 2e-6f,
                        "Intact round lost contact with the bolt during inspection");
                helper.assertTrue(bolt.m32() < ejectionTravel - 1e-6f,
                        "Reversible inspection reached the cycle ejection pose");
                helper.assertTrue(Math.abs(round.determinant3x3() - 1) < 1e-6f,
                        "Intact round changed scale during inspection");
            }
            helper.assertTrue(travel.z > .01f, "Inspection never moved the intact round out of its idle pose");
        }
        helper.succeed();
    }

    /** Both magazine states share a camera clearance during ADS and meet the original sight pose at both ends. */
    @GameTest(template = "phase0a_empty")
    public static void aimedCycleClearsTheEye(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        try (var view = resource("animations/handheld/woodtrim_view.json")) {
            var clips = parseView(view);
            var mixer = new com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Mixer();
            for (String name : new String[]{"cycle_magazine_empty", "cycle_magazine_loaded"}) {
                var clip = rig.clips.get(name);
                for (String slot : new String[]{"", "cycle"}) {
                    for (float time : new float[]{0, .65F, clip.sourceSeconds()}) {
                        float t = time / clip.sourceSeconds();
                        var hip = mixer.sample(clips, Cue.CYCLE, slot, t, t, 10, 0, 1, clip.view(), 0);
                        var hipPosition = new Vector3f(hip.x(), hip.y(), hip.z());
                        var aimed = mixer.sample(clips, Cue.CYCLE, slot, t, t, 11, 1, 1, clip.view(), 0);
                        var delta = new Vector3f(aimed.x(), aimed.y(), aimed.z()).sub(hipPosition)
                                .sub(clips.aimEndpoint().x(), clips.aimEndpoint().y(), clips.aimEndpoint().z());
                        if (time == .65F) {
                            helper.assertTrue(delta.z < -.25F && delta.y < 0 && delta.x > 0,
                                    "Aimed cycle needs forward, downward and rightward clearance");
                        } else helper.assertTrue(delta.length() < .0001F, "The cycle must meet the original sight pose");
                    }
                }
            }
        }
        helper.succeed();
    }

    /** The playable cycle shares its mechanical animation with the optional feed track. */
    @GameTest(template = "phase0a_empty")
    public static void cycleFeedsOnlyWhenRoundsRemain(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        try (var reader = resource("firearms/displays/bolt_action_rifle.json")) {
            var slots = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("clips");
            var bindings = new WeaponClipBindings(rig, slots);
            var stack = new ItemStack(FHItems.BOLT_ACTION_RIFLE.get());
            var state = stack.getOrCreateTagElement("frostedheart:firearm_greybox");
            state.putBoolean("chambered", false);
            state.putBoolean("needs_cycle", true);
            var empty = bindings.resolveHeld(Cue.CYCLE, "", stack);
            helper.assertTrue(empty == rig.clips.get("cycle_magazine_empty") && !empty.animates(rig.channelIndex("refill_cartridge")),
                    "An empty cycle showed an intact round");
            state.putInt("units", 1);
            var feed = bindings.resolveHeld(Cue.CYCLE, "", stack);
            helper.assertTrue(feed == rig.clips.get("cycle_magazine_loaded") && feed.animates(rig.channelIndex("refill_cartridge")),
                    "A cycle with a remaining round did not select its feed track");
            helper.assertTrue(bindings.resolveHeld(Cue.CYCLE, "cycle", stack) == empty,
                    "An explicit cycle slot lost precedence");
            helper.assertTrue(feed.sourceSeconds() == empty.sourceSeconds() && feed.startSeconds() == empty.startSeconds()
                            && feed.playbackSeconds() == empty.playbackSeconds(), "Cycle duration changed");
            for (int i = 0; i < rig.channelCount(); i++) {
                if (i != rig.channelIndex("refill_cartridge")) helper.assertTrue(feed.tracks()[i] == empty.tracks()[i],
                        "Cycle feed should share every track except the intact round");
            }
            var pose = new Matrix4f();
            var bolt = new Matrix4f();
            var chamber = new Matrix4f();
            var idle = bindings.resolve(Cue.REST, "idle.loaded");
            WeaponRig.samplePart(idle, rig.channelIndex("refill_cartridge"), idle.timeAt(1), chamber);
            int middle = rig.channelIndex("middle");
            int cartridge = rig.channelIndex("refill_cartridge");
            var reserve = new Matrix4f();
            WeaponRig.samplePart(feed, cartridge, feed.timeAt(0), reserve);
            for (int frame = 0; frame <= 100; frame++) {
                float time = feed.timeAt(frame / 100F);
                WeaponRig.samplePart(feed, cartridge, time, pose);
                helper.assertTrue(feed.visible(cartridge, time) && Math.abs(pose.determinant3x3() - 1) < .00001F,
                        "The reserve prop disappeared or changed size during the cycle");
                if (time <= .63226F) helper.assertTrue(pose.equals(reserve, .000001F),
                        "The reserve prop moved before the open plateau");
                if (time >= .92903F) helper.assertTrue(pose.equals(chamber, .000001F),
                        "The final feed pose does not match loaded idle");
            }
            WeaponRig.samplePart(feed, rig.channelIndex("refill_cartridge"), .70968F, pose);
            float pickupZ = pose.m32();
            WeaponRig.samplePart(feed, middle, .70968F, bolt);
            helper.assertTrue(bolt.m32() > .10F && pickupZ > chamber.m32() + .075F,
                    "The prop must start behind its final position while the cycle is open");
            var ready = new Matrix4f(pose);
            float readyHeight = ready.m31(), readySide = ready.m30(), boltStart = bolt.m32();
            helper.assertTrue(reserve.m31() < readyHeight && readyHeight < chamber.m31(),
                    "The open cycle must bring the prop from the reserve pose to the half-seated pose");

            var receiver = new Matrix4f();
            int body = rig.channelIndex("body");
            var loaded = bindings.resolve(Cue.REFILL, "reload.loaded.finish");
            int supply = rig.channelIndex("refill_supply_round");
            WeaponRig.samplePart(loaded, body, 2.545F, receiver);
            WeaponRig.samplePart(loaded, supply, 2.545F, pose);
            helper.assertTrue(receiver.invert().mul(pose).equals(ready, .00001F),
                    "Cycle and loaded refill have different pickup poses");

            var emptyRefill = bindings.resolve(Cue.REFILL, "reload.empty.finish");
            for (float time : new float[]{emptyRefill.startSeconds(), 1.65F, 1.77857F}) {
                WeaponRig.samplePart(emptyRefill, body, time, receiver);
                WeaponRig.samplePart(emptyRefill, cartridge, time, pose);
                helper.assertTrue(emptyRefill.visible(cartridge, time) && receiver.invert().mul(pose).equals(ready, .00001F),
                        "Empty refill must hold at the same pickup pose until the forward stroke");
            }
            for (int frame = 0; frame <= 100; frame++) {
                float time = net.minecraft.util.Mth.lerp(frame / 100F, .70968F, .92903F);
                WeaponRig.samplePart(feed, cartridge, time, pose);
                WeaponRig.samplePart(feed, middle, time, bolt);
                float advance = (pose.m32() - pickupZ) / (chamber.m32() - pickupZ);
                float expectedHeight = readyHeight + (chamber.m31() - readyHeight) * advance;
                helper.assertTrue(Math.abs((pose.m32() - pickupZ) - (bolt.m32() - boltStart)) < .00001F
                                && Math.abs(pose.m31() - expectedHeight) < .00001F && Math.abs(pose.m30() - readySide) < .00001F,
                        "The prop must rise continuously as it advances with the closing part");
            }
        }
        helper.succeed();
    }

    /** View-only pose changes preserve the round selected by the saved chamber fact. */
    @GameTest(template = "phase0a_empty")
    public static void chamberRoundAcrossHeldViews(GameTestHelper helper) throws IOException {
        var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
        try (var reader = resource("firearms/displays/bolt_action_rifle.json")) {
            var slots = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("clips");
            var bindings = new WeaponClipBindings(rig, slots);
            var stack = new ItemStack(FHItems.BOLT_ACTION_RIFLE.get());
            var state = stack.getOrCreateTagElement("frostedheart:firearm_greybox");
            state.putInt("units", 1);
            for (Cue cue : new Cue[]{Cue.REST, Cue.AIM, Cue.RECOVER, Cue.REFUSED}) {
                helper.assertTrue(bindings.usesIdleClock(cue), "Inherited pose must keep the idle clock in " + cue);
                state.putBoolean("chambered", false);
                var empty = bindings.resolveHeld(cue, "", stack);
                helper.assertTrue(empty == null || !empty.animates(rig.channelIndex("refill_cartridge")), "Empty chamber displayed a round in " + cue);
                state.putBoolean("chambered", true);
                var loaded = bindings.resolveHeld(cue, "", stack);
                helper.assertTrue(loaded != null && loaded == bindings.resolve(Cue.REST, "idle.loaded"),
                        "Loaded chamber lost the seated round in " + cue);
            }
            var frame = new WeaponClipBindings.Sample();
            bindings.sample(Cue.REST, stack, null, 10, 0, 0, frame);
            var loaded = frame.clip();
            helper.assertTrue(loaded != null && frame.view() != null, "The loaded rest lost its authored view");
            bindings.sample(Cue.AIM, stack, null, 11, 0, 1, frame);
            helper.assertTrue(frame.clip() == loaded && frame.view() == null && frame.cueProgress() == 1,
                    "A borrowed loaded rest must keep the round but let the aim track control the view");
            slots.addProperty("aim", "cycle_magazine_empty");
            var authoredAim = new WeaponClipBindings(rig, slots);
            helper.assertTrue(!authoredAim.usesIdleClock(Cue.AIM)
                            && authoredAim.resolveHeld(Cue.AIM, "", stack) == rig.clips.get("cycle_magazine_empty"),
                    "An authored rigid aim pose lost precedence");
            helper.assertTrue(authoredAim.resolveHeld(Cue.AIM, "idle.loaded", stack) == authoredAim.resolve(Cue.REST, "idle.loaded"),
                    "An explicit slot lost precedence");
        }
        helper.succeed();
    }

    /** Old full-length packs and new windowed exports use the same source-timeline coordinates. */
    @GameTest(template = "phase0a_empty")
    public static void authoredWindowOrWholeTimeline(GameTestHelper helper) throws IOException {
        var document = shippedDocument();
        var source = document.getAsJsonObject("clips");
        JsonObject study;
        try (var reader = resource("fixtures/woodtrim/exterior_study.json")) { study = JsonParser.parseReader(reader).getAsJsonObject(); }
        source.add("exterior_study", study);
        var window = study.getAsJsonObject("playback");
        var configured = new WeaponRig(document, id -> resource(id.getPath())).clips.get("exterior_study");
        helper.assertTrue(configured.timeAt(0) == window.get("start").getAsFloat()
                && configured.timeAt(1) == window.get("end").getAsFloat(), "Gesture must use the exported window");

        window.addProperty("start", 1.5);
        window.addProperty("end", 3.5);
        var custom = new WeaponRig(document, id -> resource(id.getPath())).clips.get("exterior_study");
        helper.assertTrue(custom.timeAt(.25F) == 2, "Resource packs can author their playback interval");

        study.remove("playback");
        var legacy = new WeaponRig(document, id -> resource(id.getPath())).clips.get("exterior_study");
        helper.assertTrue(legacy.timeAt(0) == 0 && legacy.timeAt(.5F) == legacy.sourceSeconds() * .5F,
                "An unbounded clip samples its entire source timeline");
        study.addProperty("seconds", 1);
        helper.assertTrue(new WeaponRig(document, id -> resource(id.getPath())).clips.get("exterior_study").timeAt(1) == 1,
                "A shortened legacy override must hold its final pose");
        helper.succeed();
    }

    private static InputStreamReader resource(String path) throws IOException {
        var stream = WeaponRigGameTests.class.getResourceAsStream("/assets/frostedheart/" + path);
        if (stream == null) throw new IOException("Missing test asset " + path);
        return new InputStreamReader(stream, StandardCharsets.UTF_8);
    }

    private static com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.ClipSet parseView(java.io.Reader manifest) {
        return ViewmodelClips.parse(manifest, new net.minecraft.resources.ResourceLocation("frostedheart", "view_test"),
                id -> resource(id.getPath()));
    }

    /** A discontinuous key preserves motion to its left and jumps at the authored time. */
    @GameTest(template = "phase0a_empty")
    public static void sampledTransformKeepsStepBoundary(GameTestHelper helper) {
        var document = JsonParser.parseString("""
                {"parts":["body"],"clips":{"jump":{"seconds":1,"tracks":{"body":[
                    [0,1,0,0,0,1,0,0,0,1,0,0,0],
                    [0.5,1,0,0,0,1,0,0,0,1,5,0,0,1,0,0,0,1,0,0,0,1,1,0,0],
                    [1,1,0,0,0,1,0,0,0,1,6,0,0]
                ]},"view":[{"t":0},{"t":0.5,"x":5,"before":{"x":1}},{"t":1,"x":6}]}}}""").getAsJsonObject();
        var rig = new WeaponRig(document, id -> { throw new IOException(id.toString()); });
        var clip = rig.clips.get("jump");
        var pose = new Matrix4f();
        WeaponRig.samplePart(clip, 0, .25F, pose);
        helper.assertTrue(pose.m30() == .5F, "A STEP key changed the incoming interpolation");
        WeaponRig.samplePart(clip, 0, Math.nextDown(.5F), pose);
        helper.assertTrue(Math.abs(pose.m30() - 1) < .000001F, "The left limit was lost");
        WeaponRig.samplePart(clip, 0, .5F, pose);
        helper.assertTrue(pose.m30() == 5, "The authored value did not take effect at the key");
        WeaponRig.samplePart(clip, 0, .75F, pose);
        helper.assertTrue(pose.m30() == 5.5F, "The discontinuity changed the outgoing segment");
        var mixer = new com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Mixer();
        var fallback = com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.ClipSet.IDENTITY;
        helper.assertTrue(mixer.sample(fallback, Cue.CYCLE, "", .25F, .25F, 0, 0, 1, clip.view(), 0).x() == .5F,
                "The root must approach its left limit without smearing the next key");
        helper.assertTrue(mixer.sample(fallback, Cue.CYCLE, "", .5F, .5F, 1, 0, 1, clip.view(), 0).x() == 5,
                "The root must take its new value at the authored key");
        helper.succeed();
    }

    /** The two authored variants select separate source timelines and the same four recorded parts. */
    @GameTest(template = "phase0a_empty")
    public static void shippedSoundTimelines(GameTestHelper h) throws IOException {
        try (var reader = resource("firearms/displays/bolt_action_rifle.json")) {
            var display = JsonParser.parseReader(reader).getAsJsonObject();
            var audio = new WeaponAudio(display.getAsJsonObject("sounds"), display.getAsJsonObject("soundTracks"));
            var rig = new WeaponRig(shippedDocument(), id -> resource(id.getPath()));
            var bindings = new WeaponClipBindings(rig, display.getAsJsonObject("clips"));
            var shot = audio.sounds.get("shot");
            h.assertTrue(shot.local().file() && shot.world().file() && !shot.local().equals(shot.world()), "Shot perspective");
            for (var source : java.util.List.of("cycle_magazine_empty", "cycle_magazine_loaded")) {
                var clip = rig.clips.get(source);
                var track = audio.tracks.get(source);
                h.assertTrue(track.size() == 4 && track.get(3).seconds() < clip.sourceSeconds(), "Missing authored sound keys");
                for (var key : track) {
                    var sound = audio.sounds.get(key.name());
                    for (var file : java.util.List.of(sound.local(), sound.world())) {
                        var path = "/assets/" + file.id().getNamespace() + "/sounds/" + file.id().getPath() + ".ogg";
                        try (var input = WeaponRigGameTests.class.getResourceAsStream(path)) {
                            h.assertTrue(input != null && input.read() == 'O' && input.read() == 'g' && input.read() == 'g', path);
                        }
                    }
                }
            }
            for (int duration : new int[]{16, 32, 53}) {
                Playback playback = new Playback();
                playback.update(1, Phase.CYCLING, duration, duration, 0);
                var sample = new WeaponClipBindings.Sample();
                var track = audio.tracks.get("cycle_magazine_empty");
                var cursor = new WeaponAudio.Cursor(track, 0, false);
                int heard = 0;
                for (int tick = 0; tick <= duration; tick++) {
                    float progress = playback.progress(tick, 0);
                    bindings.sample(Cue.CYCLE, ItemStack.EMPTY, playback, tick, 0, progress, sample);
                    while (cursor.poll(sample.seconds()) != null) heard++;
                    h.assertTrue(cursor.poll(sample.seconds()) == null, "Duplicate render pass");
                    h.assertTrue(heard == track.stream().filter(k -> k.seconds() <= sample.seconds()).count(), "Audio clock drift");
                }
                h.assertTrue(heard == 4 && cursor.finished(), "Incomplete timeline");
            }
        }
        h.succeed();
    }

    /** Verify late tracking, equal-time cues, skipped frames, clock correction and per-view isolation. */
    @GameTest(template = "phase0a_empty")
    public static void soundCursorIsolation(GameTestHelper h) {
        var sounds = JsonParser.parseString("{\"a\":\"test:one.ogg\",\"b\":\"test:two\",\"bad\":{}}").getAsJsonObject();
        var tracks = JsonParser.parseString("{\"clip\":[{\"seconds\":0.5,\"sound\":\"b\"},{\"seconds\":0,\"sound\":\"a\"},"
                + "{\"seconds\":0.5,\"sound\":\"a\"},{\"seconds\":0.6,\"sound\":\"missing\"}]}").getAsJsonObject();
        var audio = new WeaponAudio(sounds, tracks);
        var keys = audio.tracks.get("clip");
        var first = new WeaponAudio.Cursor(keys, 0, false);
        var late = new WeaponAudio.Cursor(keys, 0, true);
        h.assertTrue(first.poll(0).name().equals("a") && first.poll(0) == null, "Initial key");
        h.assertTrue(late.poll(.3F) == null && !late.finished(), "Tracking replayed history");
        h.assertTrue(first.poll(.7F).name().equals("b") && first.poll(.7F).name().equals("a"), "Skipped keys");
        h.assertTrue(first.poll(.1F) == null && first.finished() && !late.finished(), "Cross-view replay");
        h.assertTrue(new WeaponAudio.Cursor(keys, .5F, true).finished(), "Tracking at a key replayed it");
        h.succeed();
    }

    private static JsonObject shippedDocument() throws IOException {
        String path = "/assets/frostedheart/animations/handheld/woodtrim.json";
        var resource = WeaponRigGameTests.class.getResourceAsStream(path);
        if (resource == null) throw new IOException("Missing shipped animation " + path);
        try (var reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
