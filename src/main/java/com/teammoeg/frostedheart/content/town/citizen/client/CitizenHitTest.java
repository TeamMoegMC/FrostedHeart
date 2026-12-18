package com.teammoeg.frostedheart.content.town.citizen.client;

import com.teammoeg.frostedheart.content.town.citizen.FakeCitizenEntity;
import com.teammoeg.frostedheart.content.town.citizen.sim.CitizenState;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Client-only hit testing against the oriented parts of the citizen model. */
final class CitizenHitTest {
	private static final Int2ObjectOpenHashMap<FakeCitizenEntity> rendered = new Int2ObjectOpenHashMap<>();

	static void beginFrame() {
		rendered.clear();
	}

	static void rendered(FakeCitizenEntity entity) {
		rendered.put(entity.getCitizenId(), entity);
	}

	static int pick(Player player, float partialTick, double reach) {
		Minecraft mc = Minecraft.getInstance();
		Vec3 eye = player.getEyePosition(partialTick);
		Vec3 end = player.pick(reach, partialTick, false).getLocation();
		if (mc.hitResult instanceof EntityHitResult hit && eye.distanceToSqr(hit.getLocation()) < eye.distanceToSqr(end))
			end = hit.getLocation();
		Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
		Vec3 look = new Vec3(mc.gameRenderer.getMainCamera().getLookVector());
		double now = ClientCitizen.currentTimeSeconds();
		double nearest = eye.distanceTo(end);
		int id = -1;
		for (ClientCitizen c : ClientCitizenCache.values()) {
			Vec3 origin;
			int yaw;
			boolean sleeping = c.state == CitizenState.SLEEP;
			if (CitizenRenderCoordinator.hasDetailedOwnership(c)) {
				FakeCitizenEntity entity = rendered.get(c.id);
				if (entity == null || entity.isRemoved() || entity.level() != player.level() || entity.isInvisible())
					continue;
				origin = entity.getPosition(partialTick);
				yaw = Math.round(Mth.lerp(partialTick, entity.yBodyRotO, entity.yBodyRot) * 256 / 360) & 255;
			} else {
				if (!CitizenRenderCoordinator.hasBatchBody(c.id))
					continue;
				double[] pos = c.presentationPos(now);
				origin = new Vec3(pos[0], pos[1], pos[2]);
				yaw = sleeping ? CitizenState.DIR_TO_YAW[c.dir & 15] & 255 : c.visualYaw(now);
			}
			if (eye.distanceToSqr(origin) > (reach + 3) * (reach + 3))
				continue;
			var axes = sleeping ? CitizenBatchRenderLayout.sleepingAxes(yaw) : CitizenBatchRenderLayout.standingAxes(yaw);
			Vec3 start = local(eye.subtract(origin), axes, sleeping, c.modelScale());
			Vec3 stop = local(end.subtract(origin), axes, sleeping, c.modelScale());
			double distance = hitParts(c, start, stop, sleeping, now) * eye.distanceTo(end);
			if (distance >= nearest || !Double.isFinite(distance))
				continue;
			// In third person the eye ray can point away from the screen centre.
			if (!mc.options.getCameraType().isFirstPerson()) {
				Vec3 cameraEnd = camera.add(look.scale(camera.distanceTo(eye) + reach));
				cameraEnd = player.level().clip(new net.minecraft.world.level.ClipContext(camera, cameraEnd,
						net.minecraft.world.level.ClipContext.Block.OUTLINE,
						net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getLocation();
				if (!Double.isFinite(hitParts(c, local(camera.subtract(origin), axes, sleeping, c.modelScale()),
						local(cameraEnd.subtract(origin), axes, sleeping, c.modelScale()), sleeping, now)))
					continue;
			}
			nearest = distance;
			id = c.id;
		}
		return id;
	}

	private static Vec3 local(Vec3 v, CitizenBatchRenderLayout.Axes a, boolean sleeping, double scale) {
		double x = v.x * a.xX() + v.z * a.xZ();
		if (sleeping) {
			double y = -v.x * a.yX() - v.z * a.yZ() - CitizenBatchRenderLayout.SLEEP_MODEL_ORIGIN * scale;
			return new Vec3(x, y, v.y - CitizenBatchRenderLayout.SLEEP_SURFACE_Y)
					.scale(1 / (scale * CitizenBatchRenderLayout.SLEEP_SCALE));
		}
		return new Vec3(x, v.y, v.x * a.zX() + v.z * a.zZ()).scale(1 / scale);
	}

	// Inverse limb rotation preserves the fraction along the original ray.
	private static double hitParts(ClientCitizen citizen, Vec3 start, Vec3 end, boolean sleeping, double now) {
		double length = start.distanceTo(end);
		if (length < 1e-7)
			return Double.POSITIVE_INFINITY;
		var motion = new CitizenBatchRenderLayout.MotionSample();
		if (!sleeping)
			CitizenBatchRenderLayout.sampleBodyMotion(citizen, now, motion);
		double best = Double.POSITIVE_INFINITY;
		for (int i = 0; i < CitizenBatchRenderLayout.bodyPartCount(); i++) {
			var part = CitizenBatchRenderLayout.bodyPartAt(i);
			float angle = sleeping ? 0 : CitizenBatchRenderLayout.limbAngle(part, motion);
			if (!sleeping && citizen.isRoadClimbing() && i >= 2)
				angle = (i < 4 ? -2.2f : 0) + (float) Math.sin(now * 4) * (i < 4 ? .15f : .3f) * (i % 2 == 0 ? 1 : -1);
			Vec3 from = unrotate(start, part.pivotY(), angle);
			Vec3 to = unrotate(end, part.pivotY(), angle);
			double z = sleeping ? 0 : -part.depth() / 2;
			AABB box = new AABB(part.sideOffset() - part.width() / 2, part.minY(), z,
					part.sideOffset() + part.width() / 2, part.minY() + part.height(), z + part.depth());
			if (box.contains(from))
				return Double.POSITIVE_INFINITY;
			Vec3 hit = box.clip(from, to).orElse(null);
			if (hit != null)
				best = Math.min(best, from.distanceTo(hit) / length);
		}
		return best;
	}

	private static Vec3 unrotate(Vec3 point, float pivot, float angle) {
		return angle == 0 ? point : point.subtract(0, pivot, 0).xRot(-angle).add(0, pivot, 0);
	}
}
