package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.Cue;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
public final class WoodTrimRigGameTests {
    @GameTest(template = "phase0a_empty")
    public static void authoredPointAndInterruptedPose(GameTestHelper helper) throws Exception {
        WoodTrimRig rig = new WoodTrimRig(shippedDocument());
        helper.assertTrue(rig.clips.keySet().equals(Set.of("exterior_study", "return_to_idle", "middle_turn",
                "parts_view", "tail_flex", "pose_compare", "held_cycle", "held_refill")), "Expected source clips and held presentation");
        int middle = Arrays.asList(rig.parts).indexOf("middle");
        var cycle = rig.clips.get("middle_turn");
        var mixer = new WoodTrimRig.Mixer();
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

    /** The head and body rotate together. The guide strip, ring and rear pieces share the slide at fixed orientations. */
    @GameTest(template = "phase0a_empty")
    public static void heldCycleTurnsBeforeItTravels(GameTestHelper helper) throws IOException {
        var rig = new WoodTrimRig(shippedDocument());
        var clip = rig.clips.get("held_cycle");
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
        WoodTrimRig.samplePart(clip, middle, .36F, upright);
        var handle = upright.transformPosition(new Vector3f(.54328F, .55194F, .71166F));
        helper.assertTrue(Math.abs(handle.x - .5F) < .002F && handle.y > .59F,
                "The handle should be centered directly above the bolt before travel");
        for (int sample = 0; sample <= 200; sample++) {
            float t = sample / 200F;
            WoodTrimRig.samplePart(clip, middle, t, matrix);
            WoodTrimRig.samplePart(clip, head, t, other);
            helper.assertTrue(other.equals(matrix, .00002F), "Bolt head separated from the body at " + t);
            slide.translation(0, 0, matrix.m32());
            for (String part : slidingParts) {
                WoodTrimRig.samplePart(clip, parts.indexOf(part), t, other);
                helper.assertTrue(other.equals(slide, .00002F), part + " turned or lost the shared slide at " + t);
            }
            WoodTrimRig.samplePart(clip, receiver, t, other);
            helper.assertTrue(other.equals(identity, .00001F), "The receiver moved with the bolt at " + t);
            if (t <= .36F || t >= .72F) {
                helper.assertTrue(Math.abs(matrix.m32()) < .00001F, "Bolt traveled before opening or after seating at " + t);
            }
            if (t >= .30F && t <= .72F) {
                helper.assertTrue(Math.abs(matrix.m00() - upright.m00()) < .00001F
                                && Math.abs(matrix.m01() - upright.m01()) < .00001F,
                        "The bolt turned during the slide at " + t);
            }
        }
        WoodTrimRig.samplePart(clip, middle, .5F, matrix);
        helper.assertTrue(matrix.m32() > .06F, "The prop must visibly travel while the hand is attached");
        helper.succeed();
    }

    /** Checks the visible contact for every render sample while the two hands have different roles. */
    @GameTest(template = "phase0a_empty")
    public static void editorPalmsTravelWithMesh(GameTestHelper helper) throws IOException {
        var rig = new WoodTrimRig(shippedDocument());
        var clip = rig.clips.get("held_cycle");
        int middle = Arrays.asList(rig.parts).indexOf("middle");
        var mixer = new WoodTrimRig.Mixer();
        var palm = new Matrix4f();
        mixer.sample(rig, clip, 0, 0);
        for (int sample = 18; sample <= 79; sample++) {
            float t = sample / 100F;
            var pose = mixer.sample(rig, clip, t, 3 + t * 18);
            var contact = pose[middle].transformPosition(new Vector3f(.54328F, .55194F, .71166F));
            contact.sub(.5F, .483F, .835F).mul(2.8F);
            for (boolean leftPrimary : new boolean[] {false, true}) {
                helper.assertTrue(mixer.hand(leftPrimary, leftPrimary, palm), "Missing editor palm");
                // Both handedness options operate with the right arm. Undo its vanilla skin bob to
                // measure the knob against the palm's distal edge in skin pixels.
                var grip = palm.invert().transformPosition(new Vector3f(contact)).mul(16).rotateZ(-.1F);
                float distalEdge = leftPrimary ? .75F : .95F;
                float inset = distalEdge - grip.y;
                helper.assertTrue(grip.x > -.6F && grip.x < 3.4F && grip.z > (leftPrimary ? -3.05F : -1.45F)
                                && grip.z < (leftPrimary ? .95F : 2.55F) && inset > .03F && inset < .5F,
                        "Handle center left the shallow palm contact at " + t + " / leftPrimary=" + leftPrimary + " / " + grip);
            }
        }
        helper.succeed();
    }

    /** The transient prop exists only within its authored window and refill returns to the held pose. */
    @GameTest(template = "phase0a_empty")
    public static void refillAndEjectionUseTheirAuthoredWindows(GameTestHelper helper) throws IOException {
        var rig = new WoodTrimRig(shippedDocument());
        var cycle = rig.clips.get(WoodTrimRig.clipName(Cue.CYCLE, false));
        var refill = rig.clips.get(WoodTrimRig.clipName(Cue.REFILL, false));
        var shell = new Matrix4f();
        helper.assertTrue(!refill.animates(rig.shellPart) && !cycle.animates(rig.cartridgePart),
                "The spent shell and intact cartridge belong to separate action clips");
        for (var clip : new WoodTrimRig.Clip[] {cycle, refill}) {
            int prop = clip == cycle ? rig.shellPart : rig.cartridgePart;
            for (float boundary : new float[] {0, .20F, .95F, 1}) {
                WoodTrimRig.samplePart(clip, prop, clip.timeAt(boundary), shell);
                helper.assertTrue(Math.abs(shell.determinant3x3()) < .000001F, "Unexpected shell at " + boundary);
            }
            WoodTrimRig.samplePart(clip, prop, clip.timeAt(.54F), shell);
            helper.assertTrue(shell.determinant3x3() > .9F, "The visible prop missed the action window");
            if (clip == refill) helper.assertTrue(Math.abs(shell.determinant3x3() - 1) < .001F,
                    "The intact cartridge must use the authored scale");
        }
        int middle = Arrays.asList(rig.parts).indexOf("middle");
        var bolt = new Matrix4f();
        WoodTrimRig.samplePart(refill, middle, refill.timeAt(.54F), bolt);
        helper.assertTrue(bolt.m32() > .06F, "Loading started before the opening was visible");
        WoodTrimRig.samplePart(refill, middle, refill.timeAt(1), bolt);
        helper.assertTrue(bolt.equals(new Matrix4f(), .00001F), "Refill did not return to the closed pose");
        for (boolean leftPrimary : new boolean[] {false, true}) {
            var mixer = new WoodTrimRig.Mixer();
            var leftHand = new Matrix4f();
            var rightHand = new Matrix4f();
            mixer.sample(rig, refill, 0, 0);
            helper.assertTrue(mixer.hand(leftPrimary, !leftPrimary, leftHand), "Missing left-hand grip");
            helper.assertTrue(mixer.hand(leftPrimary, leftPrimary, rightHand), "Missing right-hand grip");
            var leftGrip = new Matrix4f(leftHand);
            var rightGrip = new Matrix4f(rightHand);
            for (int i = 1; i <= 100; i++) {
                float progress = i / 100F;
                mixer.sample(rig, refill, refill.timeAt(progress), i);
                mixer.hand(leftPrimary, !leftPrimary, leftHand);
                var gripTravel = leftHand.getTranslation(new Vector3f()).distance(leftGrip.getTranslation(new Vector3f()));
                helper.assertTrue(gripTravel < .025F, "Left palm drifted away from contact at " + progress);
                if (i == 36) helper.assertTrue(!leftGrip.equals(leftHand, .02F), "Left wrist did not react");
                if (i == 100) helper.assertTrue(leftGrip.equals(leftHand, .00001F), "Left wrist did not settle");
                if (i == 54) {
                    mixer.hand(leftPrimary, leftPrimary, rightHand);
                    helper.assertTrue(!rightGrip.equals(rightHand, .01F), "The right hand missed the loading gesture");
                }
            }
        }
        helper.succeed();
    }

    /** A manual shot animates the view and leaves the bolt seated until the next cycle input. */
    @GameTest(template = "phase0a_empty")
    public static void shotAndWaitingKeepTheClosedPose(GameTestHelper helper) {
        for (Cue cue : new Cue[] {Cue.ACCEPTED, Cue.NEEDS_CYCLE, Cue.REST, Cue.AIM}) {
            helper.assertTrue(WoodTrimRig.clipName(cue, false).isEmpty(), "Unexpected mechanical clip for " + cue);
        }
        helper.assertTrue(WoodTrimRig.clipName(Cue.CYCLE, false).equals("held_cycle"), "Cycle clip missing");
        helper.assertTrue(WoodTrimRig.clipName(Cue.ACCEPTED, true).equals("tail_flex"), "Charge feedback missing");
        helper.succeed();
    }

    /** Old full-length packs and new windowed exports use the same source-timeline coordinates. */
    @GameTest(template = "phase0a_empty")
    public static void inspectionWindowAndLegacyPacks(GameTestHelper helper) throws IOException {
        var document = shippedDocument();
        var study = document.getAsJsonObject("clips").getAsJsonObject("exterior_study");
        var window = study.getAsJsonObject("playback");
        var configured = new WoodTrimRig(document).clips.get("exterior_study");
        helper.assertTrue(configured.timeAt(0) == window.get("start").getAsFloat()
                && configured.timeAt(1) == window.get("end").getAsFloat(), "Gesture must use the exported window");

        window.addProperty("start", 1.5);
        window.addProperty("end", 3.5);
        var custom = new WoodTrimRig(document).clips.get("exterior_study");
        helper.assertTrue(custom.timeAt(.25F) == 2, "Resource packs can author their playback interval");

        study.remove("playback");
        var legacy = new WoodTrimRig(document).clips.get("exterior_study");
        helper.assertTrue(legacy.timeAt(0) == .70F && legacy.timeAt(.5F) == .70F + .75F * .5F,
                "Older full-length resources must retain the original inspection timing");
        study.addProperty("seconds", 1);
        helper.assertTrue(new WoodTrimRig(document).clips.get("exterior_study").timeAt(1) == 1,
                "A shortened legacy override must hold its final pose");
        helper.succeed();
    }

    private static JsonObject shippedDocument() throws IOException {
        String path = "/assets/frostedheart/animations/handheld/woodtrim.json";
        var resource = WoodTrimRigGameTests.class.getResourceAsStream(path);
        if (resource == null) throw new IOException("Missing shipped animation " + path);
        try (var reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
