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

package com.teammoeg.frostedheart.content.town.resource;

import java.util.*;
import java.util.stream.Collectors;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.SimpleItemKey;
import com.teammoeg.frostedheart.content.town.event.ITownResourceChangeEventListener;
import com.teammoeg.frostedheart.content.town.event.TownResourceChangeEvent;
import com.teammoeg.frostedheart.content.town.resource.watcher.IWarehouseStockWatcher;
import com.teammoeg.frostedheart.content.town.resource.watcher.IWarehouseStockWatcherNode;
import com.teammoeg.frostedheart.content.town.resource.watcher.WarehouseStockWatcher;
import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import lombok.AccessLevel;
import lombok.Setter;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import org.apache.commons.lang3.mutable.MutableBoolean;
import org.apache.commons.lang3.mutable.MutableDouble;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.io.CodecUtil;
import com.teammoeg.chorda.util.CDistHelper;
import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedheart.bootstrap.reference.FHTags;

import lombok.Getter;
import net.minecraft.world.item.ItemStack;

/**
 * 此类用于封装resources，仅提供addUnsafe和costUnsafe两个方法来修改resources，确保在修改资源数量时，occupiedCapacity也会随之修改。
 * 为保证OccupiedCapacity本身不会被意外修改，它并非作为一个service resource储存在resources中，而是以private变量的形式存在这里。
 * 此类中提供的方法都有可能产生不应出现的数据(如负数的资源或超过上限的资源)，请使用TownResourceManager来修改资源数量。
 */
public class TeamTownResourceHolder {
    private transient java.util.function.Consumer<Runnable> notificationDispatcher = Runnable::run;
    public void setNotificationDispatcher(java.util.function.Consumer<Runnable> dispatcher) {
        notificationDispatcher = dispatcher == null ? Runnable::run : dispatcher;
    }
    /**
     * The collection that saves all the resources of town.
     */
    //private Map<ItemStackResourceKey, Double> itemResources = new HashMap<>();
    //private Map<VirtualResourceAttribute, Double> virtualResources = new HashMap<>();
            //使用Object2DoubleOpenHashMap改进性能
    private final Object2DoubleOpenHashMap<ITownResourceKey> resources
            = new Object2DoubleOpenHashMap<>();

    private transient Transaction activeTransaction;

    /**
     * 同一仓储、同一线程内同步使用。现有资源动作直接读写事务中的余额。
     * 用 try-with-resources 管理作用域，检查动作结果后显式提交，否则自动回滚。
     */
    public Transaction openTransaction() {
        activeTransaction = new Transaction();
        return activeTransaction;
    }

    public final class Transaction implements AutoCloseable {
        private final Transaction parent = activeTransaction;
        private final double initialCapacity = occupiedCapacity;
        // null 表示原本没有这个键，区别于已存在的零余额。
        private final Map<ITownResourceKey, Double> before = new LinkedHashMap<>();
        private boolean closed;

        private Transaction() {}

        private void remember(ITownResourceKey key, Double value) {
            if (!before.containsKey(key)) before.put(key, value);
        }

        private void finish() {
            if (activeTransaction != this) {
                throw new IllegalStateException("Close town resource transactions in reverse order");
            }
            activeTransaction = parent;
            closed = true;
        }

        /** 子事务提交只合并回滚记录，最外层提交后才发送通知。 */
        public void commit() {
            finish();
            if (parent != null) {
                before.forEach(parent::remember);
                return;
            }
            before.forEach((key, value) -> {
                if (resources.getDouble(key) != (value == null ? 0.0 : value.doubleValue())) {
                    publishChange(key);
                }
            });
        }

        @Override
        public void close() {
            if (closed) return;
            finish();
            before.forEach((key, value) -> {
                if (value == null) resources.removeDouble(key);
                else resources.put(key, value.doubleValue());
                if (key instanceof ItemStackResourceKey) markVirtualItemsDirty();
            });
            occupiedCapacity = initialCapacity;
        }
    }

    private void rememberBeforeWrite(ITownResourceKey key) {
        if (activeTransaction != null) {
            activeTransaction.remember(key, resources.containsKey(key) ? resources.getDouble(key) : null);
        }
    }

    public final TeamTownResourceActionExecutorHandler actionExecutor = new TeamTownResourceActionExecutorHandler(this);

    /**
     * 表示已占用的资源容量。
     * 使用此类的中的addUnsafe和costUnsafe方法修改需要占用容量的资源时，已占用资源会随之修改。
     * 对于物品，每一个物品都占用1个容量。每一个需要占用容量的虚拟资源也占用1个容量。
     */
    @Getter
    private double occupiedCapacity = 0.0;

    /**
     * 变化监听。由 TeamTownData 提供；
     * 各字段 setter 通过该监听 fire 事件，从而进入增量同步的脏标记。
     * 解码阶段此值为 null，因此 setter 不会误触发脏标记。
     */
    @Getter(AccessLevel.NONE)
    @Setter
    private transient ITownResourceChangeEventListener changeListener;

    //物品索引Watcher
    public final Map<SimpleItemKey, Set<WarehouseStockWatcher>> exactIndex = new Object2ObjectOpenHashMap<>();
//    // 全监听 Watcher 集合
//    public final Set<WarehouseStockWatcher> watchAllWatchers = new ObjectOpenHashSet<>();

    /**
     * 缓存ItemResourceAttribute对应的物品。
     * 存储在城镇中的物品，在读取数据，即创建新TownResourceHolder实例时，都会顺带加入缓存中。
     * 若城镇中没有储存过改物品，物品使用AddUnsafe方法加入城镇时，也会存入缓存中。
     * 因此，这个缓存理论上涵盖了所有存储在城镇中的物品，按照某个TownResourceAttribute消耗资源时，不需要考虑没有存入缓存的物品而去遍历所有物品。
     */
    private static final Map<ItemResourceAttribute, HashSet<ItemStackResourceKey>> ITEM_RESOURCE_ATTRIBUTE_CACHE = new HashMap<>();
    private static final Map<ItemStackResourceKey, Map<ItemResourceAttribute, Double>> ITEM_RESOURCE_AMOUNTS = new HashMap<>();

    public static final double DELTA = 1.0/8192;//一个非常小的值，当资源数量小于这个值时，认为资源为0，抵消误差。

    public static final Codec<TeamTownResourceHolder> CODEC = RecordCodecBuilder.create(t -> t.group(
            //CodecUtil.mapCodec("itemStack", ItemStackResourceKey.CODEC, "amount", Codec.DOUBLE) .optionalFieldOf("itemResources",Map.of()).forGetter(o->o.itemResources),
            //CodecUtil.mapCodec("virtualKey", VirtualResourceAttribute.CODEC, "amount", Codec.DOUBLE).optionalFieldOf("virtualResources",Map.of()).forGetter(o->o.virtualResources),
            CodecUtil.mapCodec("resourceKey", ITownResourceKey.CODEC, "amount", Codec.DOUBLE).optionalFieldOf("resources",Map.of()).forGetter(o->o.resources),
            Codec.DOUBLE.optionalFieldOf("occupiedCapacity",0d).forGetter(o->o.occupiedCapacity)
            ).apply(t, TeamTownResourceHolder::new)
    );

    public TeamTownResourceHolder() {}
    public TeamTownResourceHolder(Map<ITownResourceKey, Double> resources, double occupiedCapacity) {
        this.resources.putAll(resources);
        this.occupiedCapacity = occupiedCapacity;
        removeZeros();
        updateCache();
    }

    //不输入已占用容量，自行计算。
    public TeamTownResourceHolder(Map<ITownResourceKey, Double> resources) {
        double adder = 0.0;
        for(Map.Entry<ITownResourceKey, Double> entry : resources.entrySet()){
            ITownResourceKey key = entry.getKey();
            this.resources.put(key, entry.getValue());
            if(key instanceof ItemStackResourceKey){
                adder += entry.getValue();
            } else if(key instanceof VirtualResourceAttribute virtualKey){
                adder += virtualKey.getType().needCapacity? entry.getValue() : 0;
            }
        }
        this.occupiedCapacity = adder;
        removeZeros();
        updateCache();
    }

    /**
     * 判断是否缓存了该物品。
     */
    public static boolean isCached(ItemStack pItemStack){
        ItemStack itemStack = pItemStack.copyWithCount(1);
        MutableBoolean isCached = new MutableBoolean(false);
        itemStack.getTags()
                .filter(FHTags.Items.MAP_TAG_TO_TOWN_RESOURCE_ATTRIBUTE::containsKey)
                .findFirst()
                .map(FHTags.Items.MAP_TAG_TO_TOWN_RESOURCE_ATTRIBUTE::get)
                .ifPresent(attribute -> {
                    HashSet<ItemStackResourceKey> itemOfAttribute = ITEM_RESOURCE_ATTRIBUTE_CACHE.get(attribute);
                    if(itemOfAttribute == null || itemOfAttribute.isEmpty()){
                        isCached.setValue(false);
                        return;
                    }
                    isCached.setValue(ITEM_RESOURCE_ATTRIBUTE_CACHE.get(attribute).contains(new ItemStackResourceKey(itemStack)));
                });
        return isCached.getValue();
    }

    /**
     * <b>获取【单个物品对应的的某资源数量】!!!</b>
     * @param itemStackResourceKey 物品（包装类）
     * @param attribute 物品要转化为的ItemResourceAttribute
     * @return 单个该物品能转化为输入的ItemResourceAttribute的数量
     */
    public static double getResourceAmount(ItemStackResourceKey itemStackResourceKey, ItemResourceAttribute attribute){
        if(ITEM_RESOURCE_AMOUNTS.isEmpty()) loadItemResourceAmounts();
        MutableDouble amount = new MutableDouble(0.0);
        HashSet<ItemStackResourceKey> itemsOfAttribute = ITEM_RESOURCE_ATTRIBUTE_CACHE.get(attribute);
        if(itemsOfAttribute == null || itemsOfAttribute.isEmpty()) return 0.0;
        if(itemsOfAttribute.contains(itemStackResourceKey)){
            Map<ItemResourceAttribute, Double> itemAmounts = ITEM_RESOURCE_AMOUNTS.get(itemStackResourceKey);
            amount.setValue(getConfiguredOrDefaultResourceAmount(itemStackResourceKey, attribute, itemAmounts));
        } else{
            itemStackResourceKey.getItem().builtInRegistryHolder().tags()
                    .map(FHTags.Items.MAP_TAG_TO_TOWN_RESOURCE_ATTRIBUTE::get)
                    .filter(attribute::equals)
                    .findFirst()
                    .ifPresent(attribute1 -> {
                        Map<ItemResourceAttribute, Double> itemAmounts = ITEM_RESOURCE_AMOUNTS.get(itemStackResourceKey);
                        amount.setValue(getConfiguredOrDefaultResourceAmount(itemStackResourceKey, attribute1, itemAmounts));
                    });
        }
        return amount.getValue();
    }

    /**
     * Explicit item-resource recipes remain authoritative. Resident food that
     * has no explicit override is valued from vanilla hunger plus nominal
     * saturation; every other resource keeps the historical default of 1.
     */
    private static double getConfiguredOrDefaultResourceAmount(
            ItemStackResourceKey itemStackResourceKey,
            ItemResourceAttribute attribute,
            Map<ItemResourceAttribute, Double> configuredAmounts
    ) {
        if (configuredAmounts != null && configuredAmounts.containsKey(attribute)) {
            return configuredAmounts.get(attribute);
        }
        if (attribute.getType() == ItemResourceType.RESIDENT_FOOD_LEVEL) {
            return TownFoodResourceAmount.fromItemStack(itemStackResourceKey.toItemStack(), 1.0);
        }
        return 1.0;
    }

    /**
     * 获取单个物品对应的的某资源数量。
     * @param pItemStack 物品
     * @param attribute 物品要转化为的ItemResourceAttribute
     * @return 单个该物品能转化为输入的ItemResourceAttribute的数量
     */
    public static double getResourceAmount(ItemStack pItemStack, ItemResourceAttribute attribute){
        return getResourceAmount(new ItemStackResourceKey(pItemStack), attribute);
    }

    /**
     * 获取物品的所有ItemResourceAttribute，并加入到缓存中。
     * 若加入过程中发现该物品已经缓存过，则直接跳过后续内容。
     * @param itemStackResourceKey ItemStack的包装类
     */
    public static void addItemToCache(ItemStackResourceKey itemStackResourceKey){
        itemStackResourceKey.getItem().builtInRegistryHolder().tags()
                //仅获取有对应ItemResourceAttribute的tag
                .filter(FHTags.Items.MAP_TAG_TO_TOWN_RESOURCE_ATTRIBUTE::containsKey)
                //转化为ItemResourceAttribute
                .map(ItemResourceAttribute::fromTagKey)
                //如果已经缓存过，则跳过该物品的tag
                .takeWhile(attribute -> !ITEM_RESOURCE_ATTRIBUTE_CACHE.computeIfAbsent(attribute, k -> new HashSet<>()).contains(itemStackResourceKey))
                .forEach(attribute -> ITEM_RESOURCE_ATTRIBUTE_CACHE.computeIfAbsent(attribute, k -> new HashSet<>()).add(itemStackResourceKey));
    }

    /**
     * 获取物品的所有ItemResourceAttribute，并加入到缓存中。
     * 若加入过程中发现该物品已经缓存过，则直接跳过后续内容。
     * @param pItemStack 物品
     */
    public static void addItemToCache(ItemStack pItemStack){
        addItemToCache(new ItemStackResourceKey(pItemStack));
    }



    /**
     * 获取城镇中某种或某类资源的数量。
     * 支持获取{@link ITownResourceKey}, {@link ITownResourceAttribute}和{@link ITownResourceType}的数量
     * <p>
     * 当尝试获取Attribute数量时
     * 若为ItemResourceAttribute，获取的是城镇中，所有该ItemResourceAttribute对应物品的(物品数量 * 单个物品能转化为ItemResourceAttribute数量)之和。
     * 这也是TownResourceManager中，两种cost(ItemResourceAttribute)能消耗的最大数量。
     * 举个例子，比如城镇中，有20个铁锭、10个铁块，1个铁锭可转化为1 metal_1，1个铁块可转化为9 metal_1，使用这个get方法获取metal_1的数量，会得到20*1+10*9=110.
     * </p>
     */
    public double get(IGettable thing){
        if(thing instanceof ITownResourceKey townResourceKey){
            return resources.getOrDefault(townResourceKey, 0.0);
        }
        if(thing instanceof ITownResourceAttribute attribute){
            //VirtualResourceAttribute由于同时属于ITownResourceKey，在前面处理掉了
            if(thing instanceof ItemResourceAttribute itemResourceAttribute){
                MutableDouble adder = new MutableDouble();
                // 缺键视为空集（迭代零次），避免每调用分配空 HashSet
                HashSet<ItemStackResourceKey> attrItems = ITEM_RESOURCE_ATTRIBUTE_CACHE.get(itemResourceAttribute);
                if (attrItems != null) {
                    for(ItemStackResourceKey itemStackResourceKey : attrItems){
                        adder.add(get(itemStackResourceKey) * getResourceAmount(itemStackResourceKey, itemResourceAttribute));
                    }
                }
                return adder.doubleValue();
            }
        }
        if(thing instanceof ITownResourceType type){
            double sum = 0.0;
            for(int i = 0; i <= type.getMaxLevel(); i++){
                sum += get(type.generateAttribute(i));
            }
            return sum;
        }
        return 0.0;
    }

    /**
     * 获取城镇中某个物品的储量。
     */
    public double get(ItemStack pItemStack){
        return get(new ItemStackResourceKey(pItemStack));
    }

    /**
     * Get all items stored in town.
     * @return A map that contains all items stored in town.
     */
    public Map<ItemStackResourceKey, Double> getAllItems(){
        Map<ItemStackResourceKey, Double> items = new HashMap<>();
        for(ITownResourceKey townResourceKey : resources.keySet()){
            if(townResourceKey instanceof ItemStackResourceKey itemStackResourceKey) {
                double amount = get(itemStackResourceKey);
                if (amount > DELTA) {
                    items.put(itemStackResourceKey, amount);
                }
            }
        }
        return items;
    }

    public Map<ItemStackResourceKey, Double> getAllItemsByResourceAttribute(ItemResourceAttribute itemResourceAttribute){
        Map<ItemStackResourceKey, Double> items = new HashMap<>();
        // 缺键视为空集（contains 恒 false），避免每调用分配空 HashSet
        HashSet<ItemStackResourceKey> attrItems = ITEM_RESOURCE_ATTRIBUTE_CACHE.get(itemResourceAttribute);
        for(ITownResourceKey townResourceKey : resources.keySet()){
            if(townResourceKey instanceof ItemStackResourceKey itemStackResourceKey
                    && attrItems != null && attrItems.contains(itemStackResourceKey)) {
                double amount = get(itemStackResourceKey);
                if (amount > DELTA) {
                    items.put(itemStackResourceKey, amount);
                }
            }
        }
        return items;
    }

    /**
     * Get all items of the given attribute stored in town.
     * Can't be used to change the resource.
     * @return A map that contains all items of the given attribute stored in town.
     */
    public Map<ItemStackResourceKey, Double> getAllItems(ItemResourceAttribute attribute){
        Map<ItemStackResourceKey, Double> items = new HashMap<>();
        for(ItemStackResourceKey itemStackResourceKey : ITEM_RESOURCE_ATTRIBUTE_CACHE.get(attribute)){
            double amount = get(itemStackResourceKey);
            if(amount > DELTA){
                items.put(itemStackResourceKey, amount * getResourceAmount(itemStackResourceKey, attribute));
            }
        }
        return items;
    }

    public Map<VirtualResourceAttribute, Double> getAllVirtualResources() {
        return resources.object2DoubleEntrySet().stream()
                .filter(entry -> entry.getKey() instanceof VirtualResourceAttribute)
                .collect(Collectors.toMap(
                        entry -> (VirtualResourceAttribute) entry.getKey(),
                        Map.Entry::getValue
                ));
    }

    public Map<ITownResourceKey , Double> getAllResources(){
        return Map.copyOf(resources);
    }

    /**
     * 获取城镇剩余(未被占用)的容量。
     */
    public double getCapacityLeft(){
        return this.get(VirtualResourceType.MAX_CAPACITY.generateAttribute(0)) - this.occupiedCapacity;
    }

    /**
     * 获取给定的level以上的，某ITownResourceType的资源数量之和。
     */
    public double getAllAboveLevel(ITownResourceType type, int minLevel){
        if(!type.isLevelValid(minLevel)) return 0;
        double sum = 0;
        for(int i=minLevel;i<=type.getMaxLevel();i++){
            sum += get(type.generateAttribute(i));
        }
        return sum;
    }

    /**
     * 获取给定的level之间的，某ITownResourceType的资源数量之和。
     */
    public double getAllBetweenLevel(ITownResourceType type, int minLevel, int maxLevel){
        if(!type.isLevelValid(minLevel) || !type.isLevelValid(maxLevel)) return 0;
        double sum = 0;
        for(int i=minLevel;i<=maxLevel;i++){
            sum += get(type.generateAttribute(i));
        }
        return sum;
    }

    /**
     * Add or subtract resource to the town. Add if amount >= 0, subtract if amount < 0.
     * Only used in this class.
     * Use addUnsafe and costUnsafe in this package.
     * Use methods in TownResourceManager in other classes.
     */
    private void addSigned(ITownResourceKey townResourceKey, double amount){
        rememberBeforeWrite(townResourceKey);
        if(townResourceKey instanceof ItemStackResourceKey itemStackResourceKey){
            if(itemStackResourceKey.isEmpty()) return;
            double amountExist = get(itemStackResourceKey);
            if(amountExist <= DELTA){
                addItemToCache(itemStackResourceKey);
            }
            if(Math.abs(resources.merge(itemStackResourceKey, amount, Double::sum)) <= DELTA){
                resources.removeDouble(itemStackResourceKey);
            }
            this.occupiedCapacity += amount;
            markVirtualItemsDirty();
        }
        if(townResourceKey instanceof VirtualResourceAttribute virtualResourceKey){
            resources.merge(virtualResourceKey, amount, Double::sum);
            if(virtualResourceKey.type.needCapacity){
                this.occupiedCapacity += amount;
            }
        }
        if (activeTransaction == null && amount != 0) publishChange(townResourceKey);
    }

    private void publishChange(ITownResourceKey key) {
        if (changeListener != null) changeListener.onResourceChange(new TownResourceChangeEvent(this, key));
        if (key instanceof ItemStackResourceKey) notificationDispatcher.accept(() -> notifyStockWatchers(key));
    }

    private void addSigned(ItemStack pItemStack, double amount){
        addSigned(new ItemStackResourceKey(pItemStack), amount);
    }


    /**
     * Add resource to the town without checking capacity.
     * If you want to change the resource, please use methods in TownResourceManager.
     */
    void addUnsafe(VirtualResourceAttribute key, double amount){
        if(amount < 0){
            throw new IllegalArgumentException("Amount putted in addUnsafe() must be positive.");
        }
        addSigned(key, amount);
    }

    /**
     * Add resource to the town without checking capacity.
     * If you want to change the resource, please use methods in TownResourceManager.
     * @param ItemStack ItemStack to add. The count of ItemStack will be ignored.
     * @param amount The amount that will actually be added.
     */
    void addUnsafe(ItemStack ItemStack, double amount){
        if(amount < 0) {
            throw new IllegalArgumentException("Amount putted in addUnsafe() must be positive.");
        }
        addSigned(ItemStack, amount);
    }


    /**
     * Add resource to the town without checking capacity.
     * If you want to change the resource, please use methods in TownResourceManager.
     * @param itemStack ItemStack to add. The amount will be added is the count of ItemStack
     */
    void addUnsafe(ItemStack itemStack){
        addUnsafe(itemStack, itemStack.getCount());
    }

    /**
     * Cost resource from the town without checking resource left.
     * If you want to change the resource, please use methods in TownResourceManager.
     */
    void costUnsafe(VirtualResourceAttribute key, double amount){
        if(amount < 0){
            throw new IllegalArgumentException("Amount putted in costUnsafe() must be positive.");
        }
        addSigned(key, -amount);
    }

    /**
     * Cost resource from the town without checking resource left.
     * If you want to change the resource, please use methods in TownResourceManager.
     * @param itemStack ItemStack to cost. The count of ItemStack will be ignored.
     * @param amount The amount that will actually be cost.
     */
    void costUnsafe(ItemStack itemStack, double amount){
        if(amount < 0){
            throw new IllegalArgumentException("Amount putted in costUnsafe() must be positive.");
        }
        addSigned(itemStack, -amount);
    }
    void costUnsafe(ItemStackResourceKey itemStack, double amount){
        if(amount < 0){
            throw new IllegalArgumentException("Amount putted in costUnsafe() must be positive.");
        }
        addSigned(itemStack, -amount);
    }

    /**
     * Cost resource from the town without checking resource left.
     * If you want to change the resource, please use methods in TownResourceManager.
     * @param itemStack ItemStack to cost. The amount will be cost is the count of ItemStack
     */
    void costUnsafe(ItemStack itemStack){
        costUnsafe(itemStack, itemStack.getCount());
    }

    /**
     * Set resource.
     */
    void set(VirtualResourceAttribute key, double amount){
        double different = amount - get(key);
        this.addSigned(key, different);
    }

    /**
     * 遍历存储的所有物品，获取物品对应的ItemResourceAttribute及其数量，加入到缓存中。
     */
    public void updateCache(){
        for(ITownResourceKey key : resources.keySet()){
            if(key instanceof ItemStackResourceKey itemStackResourceKey){
                if(itemStackResourceKey.isEmpty()) continue;
                addItemToCache(itemStackResourceKey);
            }
        }
    }

    /**
     * 读取所欲城镇相关的物品对应资源数量的recipe，并缓存起来。
     */
    public static void loadItemResourceAmounts(){
        for(ItemResourceAmountRecipe recipe : CUtils.filterRecipes(CDistHelper.getRecipeManager(), ItemResourceAmountRecipe.TYPE)){
            for(Map.Entry<ItemStack, Map<TagKey<Item>, Float>> entry : recipe.data.entrySet()){
                ItemStackResourceKey itemStackResourceKey = new ItemStackResourceKey(entry.getKey());
                Map<ItemResourceAttribute, Double> storedAmounts = ITEM_RESOURCE_AMOUNTS.computeIfAbsent(itemStackResourceKey, k -> new HashMap<>());
                entry.getValue().forEach((tagKey, amount) -> {
                    if(storedAmounts.containsKey(ItemResourceAttribute.fromTagKey(tagKey))){
                        FHMain.LOGGER.warn("TeamTownResourceHolder: Trying to add ItemResourceAmount data, but there is already another data existed!\n{\nItem: {}\nTag: {}\nOld Amount: {}\nNew Amount: {}\n}1", entry.getKey().getDisplayName().getString(), tagKey.location(), storedAmounts.get(ItemResourceAttribute.fromTagKey(tagKey)), amount);
                    }
                    storedAmounts.put(ItemResourceAttribute.fromTagKey(tagKey), (double)amount);
                });
            }
        }
    }

    /**
     * Remove all items and virtual resources with zero amount from map.
     */
    public void removeZeros(){
        var removed = new java.util.ArrayList<ITownResourceKey>();
        resources.object2DoubleEntrySet().removeIf(entry -> {
            if (entry.getDoubleValue() >= DELTA) return false;
            rememberBeforeWrite(entry.getKey());
            if (entry.getKey() instanceof ItemStackResourceKey) markVirtualItemsDirty();
            removed.add(entry.getKey());
            return true;
        });
        if (activeTransaction == null && changeListener != null) removed.forEach(key -> changeListener.onResourceChange(new TownResourceChangeEvent(this, key)));
    }

    /**
     * 客户端增量同步用：将一个资源直接设为指定数量（不经过容量校验）。
     * 数量近似为 0 时移除该键，与服务端 {@link #removeZeros()} 行为对齐。
     * 占用容量由单独的 {@link #setOccupiedCapacity(double)} 同步。
     */
    public void applySyncEntry(ITownResourceKey key, double amount) {
        rememberBeforeWrite(key);
        if (key instanceof ItemStackResourceKey) markVirtualItemsDirty();
        if (amount <= DELTA) {
            resources.removeDouble(key);
        } else {
            resources.put(key, amount);
        }
    }

    /**
     * 客户端增量同步用：直接覆盖已占用容量。
     * 权威值由服务端在资源增量包中一并下发，客户端无需自行重算。
     */
    public void setOccupiedCapacity(double occupiedCapacity) {
        this.occupiedCapacity = occupiedCapacity;
    }

    /**
     * 将所有服务资源设置为0
     */
    public void resetAllServices(){
        // Leveled services, such as research labor by education level, are cleared at every level.
        Arrays.stream(VirtualResourceType.values())
                .filter(type -> type.isService)
                .forEach(type -> {
                    for (int level = 0; level <= type.getMaxLevel(); level++) {
                        set(type.generateAttribute(level), 0);
                    }
                });
    }

    public void resetMaxCapacity(){
        set(VirtualResourceType.MAX_CAPACITY.generateAttribute(0), 0);
    }

    //以下为仓库menu相关
    private Map<SimpleItemKey, Long> cachedVirtualItems = Collections.emptyMap();
    private boolean isVirtualItemsDirty = true;

    public void markVirtualItemsDirty() {
        this.isVirtualItemsDirty = true;
    }

    public Map<SimpleItemKey, Long> getVirtualItemMap() {
        if (!isVirtualItemsDirty) {
            return cachedVirtualItems;
        }

        Map<SimpleItemKey, Long> items = new HashMap<>(resources.size());

        for (var entry : resources.object2DoubleEntrySet()) {
            if (entry.getKey() instanceof ItemStackResourceKey itemStackKey) {
                double amount = entry.getDoubleValue();
                if (amount > DELTA) {
                    SimpleItemKey simpleKey = SimpleItemKey.from(itemStackKey);
                    long longAmount = (long) amount;
                    items.merge(simpleKey, longAmount, Long::sum);
                }
            }
        }

        this.cachedVirtualItems = Collections.unmodifiableMap(items);
        this.isVirtualItemsDirty = false;

        return this.cachedVirtualItems;
    }

    /**
     * 为指定 Node 创建一个新的 Watcher，并立即通过 updateWatcher 交还给 Node。
     * Node 应保存返回的引用，用于后续配置。
     */
    public IWarehouseStockWatcher createWatcher(IWarehouseStockWatcherNode node) {
        WarehouseStockWatcher watcher = new WarehouseStockWatcher(node, this);
        node.updateWatcher(watcher);
        return watcher;
    }

    // 资源变化时通知
    private void notifyStockWatchers(ITownResourceKey townResourceKey) {
        if (!(townResourceKey instanceof ItemStackResourceKey itemKey)) return;
        SimpleItemKey simpleKey = SimpleItemKey.from(itemKey);
        long newAmount = (long) get(itemKey);

        // 精确匹配
        Set<WarehouseStockWatcher> exact = exactIndex.get(simpleKey);
        if (exact != null) {
            for (WarehouseStockWatcher w : java.util.List.copyOf(exact)) {
                w.getNode().onStockChange(simpleKey, newAmount);
            }
        }
        // 全监听
//        for (WarehouseStockWatcher w : watchAllWatchers) {
//            w.getNode().onStockChange(simpleKey, newAmount);
//        }
    }

}
