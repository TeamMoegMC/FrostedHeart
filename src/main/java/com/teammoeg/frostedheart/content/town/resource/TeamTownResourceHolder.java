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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.stream.Collectors;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.town.pattern.PatternTypes;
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
 * 为保证OccupiedCapacity本身不会被意外修改，它并非作为一个service resource储存在resources中，而是以private变量的形式存在这里。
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

    /** Explicitly configured items stay listed even when their maximum is unlimited. */
    public record ItemLimit(int maximum, boolean destroy) {
        public static final int UNLIMITED = -1;

        public ItemLimit {
            if (maximum == UNLIMITED) destroy = false;
        }

        static final Codec<ItemLimit> CODEC = RecordCodecBuilder.create(t -> t.group(
                Codec.intRange(UNLIMITED, Integer.MAX_VALUE).fieldOf("maximum").forGetter(ItemLimit::maximum),
                Codec.BOOL.optionalFieldOf("destroy", false).forGetter(ItemLimit::destroy)
        ).apply(t, ItemLimit::new));
    }

    /** Command value for removing a rule. Never stored as a maximum. */
    public static final int DELETE_LIMIT = -2;

    // Immutable snapshots keep reads and transaction savepoints O(1).
    private Map<ResourceLocation, ItemLimit> limits = Map.of();

    /** Shared by the short-lived workshop adapters of this warehouse, outside inventory transactions. */
    private final transient PatternTypes.WorkshopSimulator workshopSimulator = new PatternTypes.WorkshopSimulator();

    public PatternTypes.WorkshopSimulator workshopSimulator() { return workshopSimulator; }

    public final TownDemand.Rules demands = new TownDemand.Rules();
    private transient volatile Transaction activeTransaction;

    /**
     * 在当前线程开启本仓库唯一的根事务。写入立即可见，查询无需开启事务。
     * 使用 try-with-resources 管理作用域，成功时显式调用 {@link Transaction#commit()}。
     * 嵌套操作请使用 {@link Transaction#openChild()}。
     *
     * @return 当前线程持有的根事务
     * @throws IllegalStateException 仓库已有事务，或上一次事务的回调、通知尚未结束
     */
    public synchronized Transaction openTransaction() {
        if (activeTransaction != null) throw new IllegalStateException("Warehouse already has a root transaction");
        activeTransaction = new Transaction();
        return activeTransaction;
    }

    /**
     * 检查父事务属于本仓库后，在其下开启子事务。
     *
     * @param parent 本仓库当前活动的事务
     * @return 新的活动子事务
     * @throws IllegalStateException 父事务不属于本仓库、已失效或调用线程不匹配
     */
    public Transaction openChild(Transaction parent) {
        if (parent == null || parent != activeTransaction) throw new IllegalStateException("Inactive parent transaction");
        return parent.openChild();
    }

    public record Extraction<K extends ITownResourceKey>(K key, double amount) {}

    public interface TransactionListener {
        default void onCommit() {}
        default void onRollback() {}
    }

    public final class Transaction implements AutoCloseable {
        // 每层事务独立保留首次写入前的状态，同时按写入顺序汇总根事务的库存通知。
        private final Map<ITownResourceKey, InventoryChange> changes = new LinkedHashMap<>();
        private final Transaction parent = activeTransaction;
        private final Thread owner = Thread.currentThread();
        private final List<TransactionListener> listeners = new ArrayList<>();
        private boolean closed;

        private Transaction() {}

        /**
         * 开启子事务。子事务结束前，父事务不能提交或继续注册监听器。
         *
         * @return 子事务，关闭后恢复父事务
         * @throws IllegalStateException 当前事务未处于活动状态或调用线程不匹配
         */
        public Transaction openChild() {
            checkActive();
            activeTransaction = new Transaction();
            return activeTransaction;
        }

        private void checkActive() {
            if (Thread.currentThread() != owner || closed || activeTransaction != this)
                throw new IllegalStateException("Transaction must be active on its owning thread");
        }

        /**
         * 注册事务监听器。提交时按注册顺序回调，回滚时按相反顺序回调。
         *
         * @param listener 接收最终提交或回滚结果的监听器
         * @throws IllegalStateException 当前事务未处于活动状态或调用线程不匹配
         * @throws NullPointerException 监听器为 {@code null}
         */
        public void addListener(TransactionListener listener) {
            checkActive();
            listeners.add(Objects.requireNonNull(listener));
        }

        /**
         * 提交并关闭当前事务。子事务将监听器移交父事务，父事务仍可撤销这些写入。
         * 根事务的提交回调全部成功后，才按资源键通知库存净变化。
         * 提交回调抛出运行时异常时，仍会执行剩余回调，已提交的库存不会回滚。
         *
         * @throws IllegalStateException 当前事务未处于活动状态或调用线程不匹配
         */
        public void commit() {
            finish(true);
        }

        /**
         * 逆序回滚尚未提交的操作。事务已经提交或关闭时，重复调用无效果。
         *
         * @throws IllegalStateException 未关闭的事务仍有活动子事务或调用线程不匹配
         */
        @Override public void close() {
            if (!closed) finish(false);
        }

        private void finish(boolean commit) {
            checkActive();
            closed = true;
            try {
                complete(commit);
            } finally {
                changes.clear();
                activeTransaction = parent;
            }
        }

        private void complete(boolean commit) {
            if (commit && parent != null) {
                for (var listener : listeners) {
                    if (listener instanceof InventoryChange change && change.key != null
                            && parent.changes.putIfAbsent(change.key, change) != null) continue;
                    parent.listeners.add(listener);
                }
                listeners.clear();
                return;
            }
            // Keep the root reserved while callbacks and stock notifications run.
            // One failing callback must not prevent the remaining participants from finishing.
            RuntimeException failure = null;
            for (int i = 0; i < listeners.size(); i++) {
                try {
                    if (commit) listeners.get(i).onCommit();
                    else listeners.get(listeners.size() - 1 - i).onRollback();
                } catch (RuntimeException ex) {
                    if (failure == null) failure = ex;
                    else if (failure != ex) failure.addSuppressed(ex);
                }
            }
            listeners.clear();
            if (failure != null) throw failure;
            if (commit) changes.forEach((key, change) -> {
                double original = change.previous == null ? 0d : change.previous;
                if (resources.getDouble(key) != original) publishChange(key);
            });
        }
    }

    private final class InventoryChange implements TransactionListener {
        private final ITownResourceKey key;
        private final Double previous;
        private final double capacity = occupiedCapacity;
        private final Map<ResourceLocation, ItemLimit> previousLimits = limits;

        private InventoryChange(ITownResourceKey key) {
            this.key = key;
            previous = key != null && resources.containsKey(key) ? resources.getDouble(key) : null;
        }

        @Override public void onRollback() {
            occupiedCapacity = capacity;
            limits = previousLimits;
            if (key == null) return;
            if (previous == null) resources.removeDouble(key);
            else resources.put(key, previous.doubleValue());
            if (key instanceof ItemStackResourceKey) markVirtualItemsDirty();
        }
    }

    private void requireTransaction() {
        var current = activeTransaction;
        if (current == null) throw new IllegalStateException("Warehouse writes require an active transaction");
        current.checkActive();
    }

    private void rememberBeforeWrite(ITownResourceKey key) {
        requireTransaction();
        var transaction = activeTransaction;
        // null 表示容量或上限配置，不参与资源键去重。
        if (key != null && transaction.changes.containsKey(key)) return;
        var change = new InventoryChange(key);
        if (key != null) transaction.changes.put(key, change);
        transaction.listeners.add(change);
    }

    /**
     * 查询当前占用容量，包含活动事务中已执行的变更。
     *
     * @return 物品与需要占用容量的虚拟资源所占容量之和
     */
    public double getOccupiedCapacity() { return occupiedCapacity; }
    /**
     * 查询按物品注册名配置的上限。
     *
     * @return 当前规则的不可修改快照，未配置的物品不受单品上限限制
     */
    public Map<ResourceLocation, ItemLimit> itemLimits() { return limits; }

    /**
     * 在当前事务中修改单品上限。同一物品的不同 NBT 共用额度。
     * 开启销毁时立即扣除已有超额库存，优先扣除无 NBT 的物品。
     *
     * @param id 物品注册名
     * @param maximum 非负库存上限，{@link ItemLimit#UNLIMITED} 保留无限条目，{@link #DELETE_LIMIT} 移除规则
     * @param destroy 是否销毁现有库存和后续入库中超过单品上限的部分
     * @throws IllegalStateException 当前线程没有本仓库的活动事务
     */
    public void configureLimit(ResourceLocation id, int maximum, boolean destroy) {
        rememberBeforeWrite(null);
        var updated = new HashMap<>(limits);
        if (maximum < ItemLimit.UNLIMITED) updated.remove(id);
        else updated.put(id, new ItemLimit(maximum, destroy));
        limits = Map.copyOf(updated);
        if (maximum < 0 || !destroy) return;

        // 快照避免扣除时修改正在遍历的库存。客户端与服务端按相同顺序处理变体。
        var variants = resources.keySet().stream()
                .filter(ItemStackResourceKey.class::isInstance)
                .map(ItemStackResourceKey.class::cast)
                .filter(key -> id.equals(BuiltInRegistries.ITEM.getKey(key.getItem())))
                .sorted(Comparator.comparing(key -> Objects.toString(key.getCompoundTag(), "")))
                .toList();
        double excess = variants.stream().mapToDouble(this::get).sum() - maximum;
        for (var key : variants) {
            if (excess <= 0) break;
            excess -= extract(key, excess).amount();
        }
    }

    /**
     * 在当前事务中整批增加指定等级的虚拟资源。
     *
     * @param key 虚拟资源及其等级
     * @param amount 请求增加的资源量
     * @return 成功时返回请求量，容量不足或数量无效时返回零
     * @throws IllegalStateException 当前线程没有本仓库的活动事务
     */
    public double insert(VirtualResourceAttribute key, double amount) {
        requireTransaction();
        if (!(amount > 0) || !Double.isFinite(amount)) return 0;
        if (key.getType().needCapacity && amount > getCapacityLeft()) return 0;
        addSigned(key, amount);
        return amount;
    }

    /**
     * 在指定等级范围内依次扣除资源。物品按每件提供的资源单位折算。
     * 允许部分扣除，调用方要求足额时应在不足时回滚事务。
     *
     * @param type 资源类型
     * @param min 最低等级，含该等级
     * @param max 最高等级，含该等级
     * @param requested 请求扣除的资源单位数
     * @param ascending 为 {@code true} 时从低等级开始，否则从高等级开始
     * @return 实际扣除的资源单位数，等级范围无效时返回零
     * @throws IllegalStateException 当前线程没有本仓库的活动事务
     */
    public double extractLevels(ITownResourceType type, int min, int max, double requested, boolean ascending) {
        requireTransaction();
        if (min < 0 || max > type.getMaxLevel() || min > max || !(requested > 0)) return 0;
        double taken = 0;
        for (int i = 0; i <= max - min && taken < requested; i++) {
            var attribute = type.generateAttribute(ascending ? min + i : max - i);
            if (attribute instanceof VirtualResourceAttribute key) {
                taken += extract(key, requested - taken).amount();
            } else if (attribute instanceof ItemResourceAttribute item) {
                var keys = new ArrayList<>(getAllItemsByResourceAttribute(item).keySet());
                keys.sort(Comparator.comparing(ItemStackResourceKey::toString));
                for (var key : keys) {
                    double units = getResourceAmount(key, item);
                    if (!(units > 0)) continue;
                    taken += extract(key, (requested - taken) / units).amount() * units;
                    if (taken >= requested) break;
                }
            }
        }
        return taken;
    }

    /**
     * 在当前事务中尝试接收物品。只有实际存入的部分占用仓库容量。
     * 当单品规则允许销毁且限额内的部分能全部存下时，超限部分也视为交付成功。
     * 总容量不足导致的拒收不会触发销毁。
     *
     * @param stack 提供物品类型和 NBT，方法不会修改此物品堆
     * @param amount 请求交付的数量，独立于物品堆自身的数量
     * @param partial 是否允许部分接收。关闭时，无法整批接收就不写入并返回零
     * @param wholeItems 是否将可存入数量向下取整，搬运实体物品时应传入整件数量
     * @return 来源方可扣除的数量，包含实际存入量和按规则销毁的数量
     * @throws IllegalStateException 当前线程没有本仓库的活动事务
     */
    public double insert(ItemStack stack, double amount, boolean partial, boolean wholeItems) {
        return insert(stack, amount, partial, wholeItems, true);
    }

    /** Return as many whole items as fit without destroying overflow under a disposal rule. */
    public int returnItems(ItemStack stack) {
        return (int) insert(stack, stack.getCount(), true, true, false);
    }

    private double insert(ItemStack stack, double amount, boolean partial, boolean wholeItems, boolean allowDisposal) {
        requireTransaction();
        if (stack.isEmpty() || !(amount > 0) || !Double.isFinite(amount)) return 0;
        ItemLimit limit = limits.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        double allowed = amount;
        if (limit != null && limit.maximum() != ItemLimit.UNLIMITED) {
            double left = limit.maximum();
            for (var entry : resources.object2DoubleEntrySet()) {
                if (entry.getKey() instanceof ItemStackResourceKey key && key.getItem() == stack.getItem())
                    left -= entry.getDoubleValue();
            }
            allowed = Math.min(amount, Math.max(0, left));
            if (wholeItems) allowed = Math.floor(allowed);
        }
        double stored = Math.min(allowed, Math.max(0, getCapacityLeft()));
        if (wholeItems) stored = Math.floor(stored);
        // A shortage of general warehouse space never triggers disposal.
        double accepted = allowDisposal && limit != null && limit.destroy() && stored == allowed ? amount : stored;
        if (!partial && accepted < amount) return 0;
        if (stored > 0) addSigned(new ItemStackResourceKey(stack), stored);
        return accepted;
    }

    /** Count whole, eligible items only until the threshold is reached, without collecting candidates. */
    public boolean hasItems(TagKey<Item> tag, int required, java.util.function.Predicate<ItemStackResourceKey> eligible) {
        if (required <= 0) return true;
        for (var entry : resources.object2DoubleEntrySet()) {
            if (entry.getDoubleValue() >= 1 && entry.getKey() instanceof ItemStackResourceKey key
                    && key.getItem().builtInRegistryHolder().is(tag) && eligible.test(key)) {
                required -= (int) entry.getDoubleValue();
                if (required <= 0) return true;
            }
        }
        return false;
    }

    /**
     * 返回指定标签下至少有一件完整库存的实物键，保留各自的 NBT。
     * 只收集匹配键，调用方可以在遍历结果时扣空对应的库存。
     */
    public List<ItemStackResourceKey> matchingItems(TagKey<Item> tag) {
        List<ItemStackResourceKey> matches = new ArrayList<>();
        for (var entry : resources.object2DoubleEntrySet()) {
            if (entry.getDoubleValue() >= 1 && entry.getKey() instanceof ItemStackResourceKey key
                    && key.getItem().builtInRegistryHolder().is(tag)) matches.add(key);
        }
        return matches;
    }

    /**
     * 在当前事务中按标签跨多个实物键扣除整件物品，保留每个键的小数余量。
     * 库存不足时返回已扣明细，要求足额的调用方可关闭事务回滚。
     *
     * @param tag 物品标签
     * @param requested 最多扣除的件数，非正数不扣除
     * @return 每个实际扣除的物品键（含 NBT）及数量
     * @throws IllegalStateException 当前线程没有本仓库的活动事务
     */
    public List<Extraction<ItemStackResourceKey>> extract(TagKey<Item> tag, int requested) {
        requireTransaction();
        if (requested <= 0) return List.of();
        List<Extraction<ItemStackResourceKey>> taken = new ArrayList<>();
        for (var key : matchingItems(tag)) {
            var part = extract(key, Math.min(requested, Math.floor(get(key))));
            if (part.amount() <= 0) continue;
            taken.add(part);
            requested -= (int) part.amount();
            if (requested == 0) break;
        }
        return taken;
    }

    /**
     * 按精确库存键扣除资源。库存不足时只扣除可用量，调用方决定是否提交。
     *
     * @param <K> 具体库存键类型
     * @param key 包含 NBT 的物品键或指定等级的虚拟资源键
     * @param requested 请求扣除的数量
     * @return 原库存键和实际扣除量，未扣除时数量为零
     * @throws IllegalStateException 当前线程没有本仓库的活动事务
     */
    public <K extends ITownResourceKey> Extraction<K> extract(K key, double requested) {
        requireTransaction();
        if (!(requested > 0)) return new Extraction<>(key, 0);
        double available = get(key);
        double amount = Math.min(available, requested);
        if (!(amount > 0)) return new Extraction<>(key, 0);
        addSigned(key, -amount);
        return new Extraction<>(key, available - get(key));
    }

    /**
     * 表示已占用的资源容量。
     * 对于物品，每一个物品都占用1个容量。每一个需要占用容量的虚拟资源也占用1个容量。
     */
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

    // Before 50182cba6 separate item and virtual maps used nested ItemStack and type fields.
    private static final Codec<ItemStackResourceKey> OLD_ITEM = ItemStack.CODEC.fieldOf("itemStack")
            .codec().xmap(ItemStackResourceKey::new, ItemStackResourceKey::toItemStack);
    private static final Codec<VirtualResourceAttribute> OLD_VIRTUAL = RecordCodecBuilder.create(t -> t.group(
            VirtualResourceType.CODEC.fieldOf("type").forGetter(VirtualResourceAttribute::getType),
            Codec.INT.optionalFieldOf("level", 0).forGetter(VirtualResourceAttribute::getLevel)
    ).apply(t, VirtualResourceAttribute::of));

    public static final Codec<TeamTownResourceHolder> CODEC = RecordCodecBuilder.create(t -> t.group(
            CodecUtil.mapCodec("resourceKey", ITownResourceKey.CODEC, "amount", Codec.DOUBLE)
                    .optionalFieldOf("resources").forGetter(o -> Optional.of(o.resources)),
            Codec.DOUBLE.optionalFieldOf("occupiedCapacity").forGetter(o -> Optional.of(o.occupiedCapacity)),
            Codec.unboundedMap(Codec.STRING, net.minecraft.resources.ResourceLocation.CODEC.listOf())
                    .optionalFieldOf("demandOrders", Map.of()).forGetter(o -> o.demands.save()),
            Codec.unboundedMap(ResourceLocation.CODEC, ItemLimit.CODEC)
                    .optionalFieldOf("itemLimits", Map.of()).forGetter(o -> o.limits),
            CodecUtil.mapCodec("itemStack", OLD_ITEM, "amount", Codec.DOUBLE)
                    .optionalFieldOf("itemResources", Map.of()).forGetter(o -> Map.of()),
            CodecUtil.mapCodec("virtualKey", OLD_VIRTUAL, "amount", Codec.DOUBLE)
                    .optionalFieldOf("virtualResources", Map.of()).forGetter(o -> Map.of())
    ).apply(t, TeamTownResourceHolder::restore));

    public TeamTownResourceHolder() {}

    private static TeamTownResourceHolder restore(Optional<Map<ITownResourceKey, Double>> current,
            Optional<Double> occupied, Map<String, List<net.minecraft.resources.ResourceLocation>> orders,
            Map<ResourceLocation, ItemLimit> limits,
            Map<ItemStackResourceKey, Double> items, Map<VirtualResourceAttribute, Double> virtual) {
        var balances = current.orElseGet(() -> {
            Map<ITownResourceKey, Double> merged = new HashMap<>(items);
            merged.putAll(virtual);
            return merged;
        });
        var holder = occupied.isPresent() ? new TeamTownResourceHolder(balances, occupied.get())
                : new TeamTownResourceHolder(balances);
        holder.demands.load(orders);
        holder.limits = Map.copyOf(limits);
        return holder;
    }

    public TeamTownResourceHolder(Map<ITownResourceKey, Double> resources, double occupiedCapacity) {
        this.resources.putAll(resources);
        this.occupiedCapacity = occupiedCapacity;
        this.resources.object2DoubleEntrySet().removeIf(entry -> entry.getDoubleValue() < DELTA);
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
        this.resources.object2DoubleEntrySet().removeIf(entry -> entry.getDoubleValue() < DELTA);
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

    /** Catalog previews have no stock cache entry until the first delivery. */
    public static double catalogAmount(ItemStack stack, ItemResourceAttribute attribute) {
        if (!stack.is(attribute.toTagKey())) return 0;
        if (ITEM_RESOURCE_AMOUNTS.isEmpty()) loadItemResourceAmounts();
        var key = new ItemStackResourceKey(stack);
        return getConfiguredOrDefaultResourceAmount(key, attribute, ITEM_RESOURCE_AMOUNTS.get(key));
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

    }

    private void publishChange(ITownResourceKey key) {
        if (changeListener != null) changeListener.onResourceChange(new TownResourceChangeEvent(this, key));
        if (key instanceof ItemStackResourceKey) notificationDispatcher.accept(() -> notifyStockWatchers(key));
    }

    private void addSigned(ItemStack pItemStack, double amount){
        addSigned(new ItemStackResourceKey(pItemStack), amount);
    }


    private void set(VirtualResourceAttribute key, double amount){
        double different = amount - get(key);
        this.addSigned(key, different);
    }

    /**
     * 遍历存储的所有物品，获取物品对应的ItemResourceAttribute及其数量，加入到缓存中。
     */
    private void updateCache(){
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
        requireTransaction();
        resources.object2DoubleEntrySet().removeIf(entry -> {
            if (entry.getDoubleValue() >= DELTA) return false;
            rememberBeforeWrite(entry.getKey());
            if (entry.getKey() instanceof ItemStackResourceKey) markVirtualItemsDirty();
            return true;
        });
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
        rememberBeforeWrite(null);
        this.occupiedCapacity = occupiedCapacity;
    }

    /**
     * 将所有服务资源设置为0
     */
    public void resetAllServices(){
        requireTransaction();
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

    private void markVirtualItemsDirty() {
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
