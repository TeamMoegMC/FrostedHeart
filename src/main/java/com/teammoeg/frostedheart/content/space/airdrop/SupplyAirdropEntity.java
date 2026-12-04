package com.teammoeg.frostedheart.content.space.airdrop;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.network.NetworkHooks;

/** Saved parachute cargo. Descends at a limited speed and releases its exact contents once on a grounded melee hit. */
public final class SupplyAirdropEntity extends Entity {
    private static final EntityDataAccessor<Boolean> LANDED=SynchedEntityData.defineId(SupplyAirdropEntity.class,EntityDataSerializers.BOOLEAN);
    private List<ItemStack> cargo=List.of();
    private UUID orderId;
    private int interpolationSteps;
    private double targetX,targetY,targetZ;
    private int landedTicks;
    public SupplyAirdropEntity(EntityType<?> type,Level level) { super(type,level);blocksBuilding=true; }
    @Override protected void defineSynchedData() { entityData.define(LANDED,false); }
    public boolean isLanded() { return entityData.get(LANDED); }
    public int landedTicks() { return landedTicks; }
    public void setCargo(UUID id,List<ItemStack> items) { orderId=id;cargo=items.stream().map(ItemStack::copy).toList(); }
    public List<ItemStack> cargo() { return cargo.stream().map(ItemStack::copy).toList(); }
    @Override public void tick() {
        super.tick();
        if(isLanded())landedTicks++;
        if(level().isClientSide) {
            if(interpolationSteps>0) {
                setPos(getX()+(targetX-getX())/interpolationSteps,getY()+(targetY-getY())/interpolationSteps,getZ()+(targetZ-getZ())/interpolationSteps);
                interpolationSteps--;
            }
        } else if(!isLanded()) {
            setDeltaMovement(0,-0.15,0);move(MoverType.SELF,getDeltaMovement());
            if(onGround()) {
                entityData.set(LANDED,true);setDeltaMovement(0,0,0);playSound(SoundEvents.WOOD_PLACE,0.8F,0.7F);
            }
        }
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport) {
        targetX=x;targetY=y;targetZ=z;interpolationSteps=steps;
    }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeCollidedWith() { return !isRemoved(); }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(1.5,3.5,1.5); }
    @Override public boolean hurt(DamageSource source,float amount) {
        if(isRemoved() || !isLanded() || !(source.getDirectEntity() instanceof Player))return false;
        if(level().isClientSide)return true;
        List<ItemStack> drops=cargo;cargo=List.of();discard();
        playSound(SoundEvents.WOOD_BREAK,0.9F,0.9F);
        for(ItemStack item:drops) {
            ItemStack remainder=item.copy();
            while(!remainder.isEmpty())spawnAtLocation(remainder.split(remainder.getMaxStackSize()));
        }
        return true;
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(LANDED,tag.getBoolean("Landed"));
        if(tag.hasUUID("Order"))orderId=tag.getUUID("Order");
        List<ItemStack> items=new ArrayList<>();
        for(Tag entry:tag.getList("Cargo",Tag.TAG_COMPOUND)) { ItemStack stack=ItemStack.of((CompoundTag)entry);if(!stack.isEmpty())items.add(stack); }
        cargo=List.copyOf(items);
        if(isLanded())landedTicks=12;
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putBoolean("Landed",isLanded());if(orderId!=null)tag.putUUID("Order",orderId);
        ListTag items=new ListTag();for(ItemStack stack:cargo)items.add(stack.save(new CompoundTag()));tag.put("Cargo",items);
    }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
}
