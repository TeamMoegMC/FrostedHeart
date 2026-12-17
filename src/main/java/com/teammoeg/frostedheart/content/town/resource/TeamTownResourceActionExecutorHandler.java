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

import com.teammoeg.frostedheart.content.town.resource.action.*;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

public class TeamTownResourceActionExecutorHandler extends AbstractActionExecutorHandler{
    //进行操作的数据本身
    public final TeamTownResourceHolder resourceHolder;

    TeamTownResourceActionExecutorHandler(TeamTownResourceHolder resourceHolder) {
        this.resourceHolder = resourceHolder;
        registerExecutor(TownResourceActions.ItemResourceAttributeCostAction.class, new ItemResourceAttributeCostActionExecutor());
        registerExecutor(TownResourceActions.ItemStackAction.class, new ItemStackActionExecutor());
        registerExecutor(TownResourceActions.TownResourceTypeCostAction.class, new TownResourceTypeCostActionExecutor());
        registerExecutor(TownResourceActions.VirtualResourceAttributeAction.class, new VirtualResourceAttributeActionExecutor());
        registerExecutor(TownResourceActions.ItemResourceAction.class, new ItemResourceActionExecutor());
        registerExecutor(TownResourceActions.GetAction.class, new GetActionExecutor());
    }

    //以下为各个Action分别的Executor
    public class ItemResourceAttributeCostActionExecutor implements ITownResourceActionExecutor<TownResourceActions.ItemResourceAttributeCostAction, TownResourceActionResults.ItemResourceAttributeCostActionResult> {

        @Override
        public TownResourceActionResults.ItemResourceAttributeCostActionResult execute(TownResourceActions.ItemResourceAttributeCostAction action) {
            try (var tx = resourceHolder.openTransaction()) {
                var result = execute(action, tx);
                tx.commit();
                return result;
            }
        }

        private TownResourceActionResults.ItemResourceAttributeCostActionResult execute(TownResourceActions.ItemResourceAttributeCostAction action, TeamTownResourceHolder.Transaction resourceHolder) {
            double availableAmount;
            availableAmount = resourceHolder.get(action.resourceToModify());
            double toCost = action.amount();
            if(availableAmount<action.amount()){
                if(action.actionMode()==ResourceActionMode.ATTEMPT || availableAmount<= TeamTownResourceHolder.DELTA){
                    return new TownResourceActionResults.ItemResourceAttributeCostActionResult(action, false, 0, action.amount(), Collections.emptyMap());
                } else if(action.actionMode()==ResourceActionMode.MAXIMIZE){
                    toCost = availableAmount;
                }
            }
            double toCostCopy = toCost;//toCost接下来会修改，复制一份用于记录数量
            Map<ItemStackResourceKey, Double> costDetail = new HashMap<>();
            Map<ItemStackResourceKey, Double> items = resourceHolder.getAllItemsByResourceAttribute(action.resourceToModify());
            List<ItemStackResourceKey> orderedItems = new ArrayList<>(items.keySet());
            orderedItems.sort(Comparator.comparing(ItemStackResourceKey::toString));
            for(ItemStackResourceKey itemStackResourceKey : orderedItems){
                double itemResourceAmount = TeamTownResourceHolder.getResourceAmount(itemStackResourceKey, action.resourceToModify());
                double itemLeft = resourceHolder.get(itemStackResourceKey);
                double itemAmountToCost = Math.min(toCost/itemResourceAmount, itemLeft);
                costDetail.put(itemStackResourceKey, itemAmountToCost);
                resourceHolder.costUnsafe(itemStackResourceKey, itemAmountToCost);
                toCost -= itemAmountToCost * itemResourceAmount;
                if(toCost<= TeamTownResourceHolder.DELTA) break;
            }
            return new TownResourceActionResults.ItemResourceAttributeCostActionResult(action, true, toCostCopy, action.amount() - toCostCopy, costDetail);
        }
    }

    public class ItemStackActionExecutor implements ITownResourceActionExecutor<TownResourceActions.ItemStackAction, TownResourceActionResults.ItemStackActionResult> {
        @Override
        public TownResourceActionResults.ItemStackActionResult execute(TownResourceActions.ItemStackAction action) {
            try (var tx = resourceHolder.openTransaction()) {
                var result = execute(action, tx);
                tx.commit();
                return result;
            }
        }

        private TownResourceActionResults.ItemStackActionResult execute(TownResourceActions.ItemStackAction action, TeamTownResourceHolder.Transaction resourceHolder) {
            int amount = action.itemToModify().getCount();
            if (action.isAdd()) {
                int accepted = (int) resourceHolder.insert(action.itemToModify(), amount,
                        action.actionMode() == ResourceActionMode.MAXIMIZE, true);
                return new TownResourceActionResults.ItemStackActionResult(action, accepted == amount,
                        action.itemToModify().copyWithCount(accepted), action.itemToModify().copyWithCount(amount - accepted));
            }
            int taken = (int) Math.floor(Math.min(amount, Math.max(0, resourceHolder.get(action.itemToModify()))));
            if (taken < amount && action.actionMode() == ResourceActionMode.ATTEMPT) taken = 0;
            if (taken > 0) resourceHolder.costUnsafe(action.itemToModify(), taken);
            return new TownResourceActionResults.ItemStackActionResult(action, taken == amount,
                    action.itemToModify().copyWithCount(taken), action.itemToModify().copyWithCount(amount - taken));
        }
    }

    public class TownResourceTypeCostActionExecutor implements ITownResourceActionExecutor<TownResourceActions.TownResourceTypeCostAction, TownResourceActionResults.TownResourceTypeCostActionResult> {
        @Override
        public TownResourceActionResults.TownResourceTypeCostActionResult execute(TownResourceActions.TownResourceTypeCostAction action) {
            try (var tx = resourceHolder.openTransaction()) {
                var result = execute(action, tx);
                tx.commit();
                return result;
            }
        }

        private TownResourceActionResults.TownResourceTypeCostActionResult execute(TownResourceActions.TownResourceTypeCostAction action, TeamTownResourceHolder.Transaction resourceHolder) {
            double availableAmount = resourceHolder.get(action.resourceToCost());
            double toCost = action.amount();
            if(action.amount() > availableAmount){
                if(action.actionMode()==ResourceActionMode.ATTEMPT || availableAmount<= TeamTownResourceHolder.DELTA){
                    return new TownResourceActionResults.TownResourceTypeCostActionResult(action, false, 0, action.amount(), Collections.emptyList());
                } else if(action.actionMode()==ResourceActionMode.MAXIMIZE){
                    toCost = availableAmount;
                }
            }
            int startLevel;
            Predicate<Integer> levelLimit;
            int step;
            if (action.order() == ResourceActionOrder.ASCENDING) {
                startLevel = action.minLevel();
                levelLimit = level -> level <= action.maxLevel();
                step = 1;
            } else {
                startLevel = action.maxLevel();
                levelLimit = level -> level >= action.minLevel();
                step = -1;
            }
            double toCostCopy = toCost;
            java.util.List<ITownResourceAttributeActionResult<?>> details = new java.util.ArrayList<>();
            for(int level = startLevel ; levelLimit.test(level) ; level += step){
                ITownResourceAction<? extends ITownResourceAttributeActionResult<?>> attributeAction = TownResourceActions.createAttributeCostAction(action.resourceToCost().generateAttribute(level), toCost, ResourceActionMode.MAXIMIZE);
                ITownResourceAttributeActionResult<?> result = TeamTownResourceActionExecutorHandler.this.executeFuzzy(attributeAction);
                details.add(result);
                toCost = result.residualAmount();
                if(toCost<= TeamTownResourceHolder.DELTA) break;
            }
            return new TownResourceActionResults.TownResourceTypeCostActionResult(action, action.amount() <= availableAmount, toCostCopy, action.amount() - toCostCopy, details);
        }
    }

    public class VirtualResourceAttributeActionExecutor implements ITownResourceActionExecutor<TownResourceActions.VirtualResourceAttributeAction, TownResourceActionResults.VirtualResourceAttributeActionResult> {
        @Override
        public TownResourceActionResults.VirtualResourceAttributeActionResult execute(TownResourceActions.VirtualResourceAttributeAction action) {
            try (var tx = resourceHolder.openTransaction()) {
                var result = execute(action, tx);
                tx.commit();
                return result;
            }
        }

        private TownResourceActionResults.VirtualResourceAttributeActionResult execute(TownResourceActions.VirtualResourceAttributeAction action, TeamTownResourceHolder.Transaction resourceHolder) {
            double availableAmount;
            if(action.isAdd()){
                if(action.resourceToModify().getType().needCapacity){
                    availableAmount = resourceHolder.getCapacityLeft();
                } else{
                    availableAmount = Double.POSITIVE_INFINITY;
                }
            }
            else availableAmount = resourceHolder.get(action.resourceToModify());
            double toModify = action.amount();
            if(availableAmount < action.amount()){
                if(action.actionMode() == ResourceActionMode.ATTEMPT || availableAmount <= TeamTownResourceHolder.DELTA){
                    return new TownResourceActionResults.VirtualResourceAttributeActionResult(action, false, 0, action.amount());
                } else if(action.actionMode() == ResourceActionMode.MAXIMIZE){
                    toModify = availableAmount;
                }
            }
            if(action.isAdd()){
                resourceHolder.addUnsafe(action.resourceToModify(), toModify);
            } else{
                resourceHolder.costUnsafe(action.resourceToModify(), toModify);
            }
            if(availableAmount < action.amount()){
                return new TownResourceActionResults.VirtualResourceAttributeActionResult(action, false, toModify, action.amount() - toModify);
            } else{
                return new TownResourceActionResults.VirtualResourceAttributeActionResult(action, true, toModify, 0);
            }
        }
    }

    public class ItemResourceActionExecutor implements ITownResourceActionExecutor<TownResourceActions.ItemResourceAction, TownResourceActionResults.ItemResourceActionResult> {
        @Override
        public TownResourceActionResults.ItemResourceActionResult execute(TownResourceActions.ItemResourceAction action) {
            try (var tx = resourceHolder.openTransaction()) {
                var result = execute(action, tx);
                tx.commit();
                return result;
            }
        }

        private TownResourceActionResults.ItemResourceActionResult execute(TownResourceActions.ItemResourceAction action, TeamTownResourceHolder.Transaction resourceHolder) {
            double amount = action.amount();
            double modified;
            if (action.isAdd()) {
                modified = resourceHolder.insert(action.itemToModify(), amount,
                        action.actionMode() == ResourceActionMode.MAXIMIZE, false);
            } else {
                modified = TownInventoryModel.modifiedAmount(amount, resourceHolder.get(action.itemToModify()), action.actionMode());
                if (modified > 0) resourceHolder.costUnsafe(action.itemToModify(), modified);
            }
            return new TownResourceActionResults.ItemResourceActionResult(action, modified == amount, modified, amount - modified);
        }
    }

    public class GetActionExecutor implements ITownResourceActionExecutor<TownResourceActions.GetAction, TownResourceActionResults.GetActionResult> {
        @Override
        public TownResourceActionResults.GetActionResult execute(TownResourceActions.GetAction action) {
            try (var tx = resourceHolder.openTransaction()) {
                var result = execute(action, tx);
                tx.commit();
                return result;
            }
        }

        private TownResourceActionResults.GetActionResult execute(TownResourceActions.GetAction action, TeamTownResourceHolder.Transaction resourceHolder) {
            double amount = resourceHolder.get(action.toGet());
            return new TownResourceActionResults.GetActionResult(action, amount);
        }
    }
}
