package com.hbr_mc.item;

import com.hbr_mc.attribute.ModAttributes;
import com.hbr_mc.component.ModComponents;
import com.hbr_mc.entity.EntityCancer;
import com.hbr_mc.entity.ModEntities;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.Spawner;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 指定六维属性的星癌体刷怪蛋，对应 1.12.2 的 {@code items/ItemSpawnTestCancer}（注册 ID：{@code accurate_spawner}）。
 *
 * <p><b>为什么不继承 {@code SpawnEggItem}</b>：{@code SpawnEggItem} 构造器会把自身写进按
 * {@code EntityType} 索引的全局 {@code SPAWN_EGGS} 表，若传入已有星癌体实体类型会覆盖
 * {@code ModItems.C_*_SPAWN_EGG}。因此这里直接继承 {@link Item}，用强类型数据组件
 * {@link ModComponents#SPAWNER_ENTITY_ID} 与 {@link ModComponents#SPAWNER_ATTR} 记录目标实体与六维数值。
 */
public class AccurateSpawnerItem extends Item {

    /** 创造栏里列出的属性档位：50, 100, ..., 450（与 1.12.2 的 {@code for (attr = 50; attr < 500; attr += 50)} 一致）。 */
    public static final int ATTR_MIN = 50;
    public static final int ATTR_MAX_EXCLUSIVE = 500;
    public static final int ATTR_STEP = 50;

    public AccurateSpawnerItem(Settings settings) {
        super(settings);
    }

    /** 构造指定实体与六维属性值的物品堆。 */
    public static ItemStack createStack(EntityType<?> entityType, int attr) {
        ItemStack stack = new ItemStack(ModItems.ACCURATE_SPAWNER);
        stack.set(ModComponents.SPAWNER_ENTITY_ID, Registries.ENTITY_TYPE.getId(entityType));
        stack.set(ModComponents.SPAWNER_ATTR, attr);
        return stack;
    }

    /** 读取物品堆记录的目标实体类型；未设置或未知时返回 {@code null}。 */
    @Nullable
    public static EntityType<?> getEntityType(ItemStack stack) {
        Identifier id = stack.get(ModComponents.SPAWNER_ENTITY_ID);
        if (id == null) {
            return null;
        }
        return Registries.ENTITY_TYPE.getOrEmpty(id).orElse(null);
    }

    /** 读取物品堆记录的六维属性基值；缺失时按 0 处理（与 1.12.2 {@code IDLNBTUtil.GetState} 一致）。 */
    public static int getAttr(ItemStack stack) {
        return stack.getOrDefault(ModComponents.SPAWNER_ATTR, 0);
    }

    /** 创造栏变体：5 种星癌体 × 9 档属性（50..450，步长 50），共 45 个。 */
    public static List<ItemStack> creativeVariants() {
        EntityType<?>[] types = {
                ModEntities.C_SLASHER,
                ModEntities.C_CREST_HOPPER,
                ModEntities.C_SMALL_HOPPER,
                ModEntities.C_DOLL,
                ModEntities.C_MARIONETTE
        };
        List<ItemStack> variants = new ArrayList<>(types.length * 9);
        for (EntityType<?> type : types) {
            for (int attr = ATTR_MIN; attr < ATTR_MAX_EXCLUSIVE; attr += ATTR_STEP) {
                variants.add(createStack(type, attr));
            }
        }
        return variants;
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        World world = context.getWorld();
        if (!(world instanceof ServerWorld serverWorld)) {
            return ActionResult.SUCCESS;
        }

        ItemStack stack = context.getStack();
        PlayerEntity player = context.getPlayer();
        BlockPos pos = context.getBlockPos();
        Direction side = context.getSide();

        if (player != null && !world.canPlayerModifyAt(player, pos)) {
            return ActionResult.FAIL;
        }

        EntityType<?> entityType = getEntityType(stack);
        if (entityType == null) {
            return ActionResult.PASS;
        }

        BlockState state = world.getBlockState(pos);
        if (world.getBlockEntity(pos) instanceof Spawner spawner) {
            spawner.setEntityType(entityType, world.getRandom());
            world.updateListeners(pos, state, state, Block.NOTIFY_ALL);
            world.emitGameEvent(player, GameEvent.BLOCK_CHANGE, pos);
            stack.decrementUnlessCreative(1, player);
            return ActionResult.CONSUME;
        }

        BlockPos spawnPos = state.getCollisionShape(world, pos).isEmpty() ? pos : pos.offset(side);
        Entity entity = entityType.spawnFromItemStack(
                serverWorld,
                stack,
                player,
                spawnPos,
                SpawnReason.SPAWN_EGG,
                true,
                !Objects.equals(pos, spawnPos) && side == Direction.UP
        );

        if (entity != null) {
            if (entity instanceof EntityCancer cancer) {
                applyAttr(stack, cancer);
            }
            stack.decrementUnlessCreative(1, player);
            world.emitGameEvent(player, GameEvent.ENTITY_PLACE, pos);
        }

        return ActionResult.CONSUME;
    }

    /** 将物品堆记录的六维属性设为实体基值（保留 {@code initialize} 施加的群系持久加成）。 */
    public static void applyAttr(ItemStack stack, EntityCancer cancer) {
        int attr = getAttr(stack);
        for (RegistryEntry<EntityAttribute> attribute : ModAttributes.SIX) {
            EntityAttributeInstance instance = cancer.getAttributeInstance(attribute);
            if (instance != null) {
                instance.setBaseValue(attr);
            }
        }
    }

    @Override
    public Text getName(ItemStack stack) {
        Text base = Text.translatable(getTranslationKey(), getAttr(stack));
        EntityType<?> entityType = getEntityType(stack);
        if (entityType != null) {
            return base.copy().append(Text.literal(" ")).append(entityType.getName());
        }
        return base;
    }
}
