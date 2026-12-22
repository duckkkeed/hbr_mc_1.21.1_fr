package com.hbr_mc.entity;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.world.World;

/**
 * 纳比史莱姆，对应 1.12.2 的 {@code entities/EntityNabiSlime}。
 *
 * <p>由佩戴 {@code leaf_circlet} 死亡时生成；无索敌目标、静音（屏蔽跳跃与落地音效）、不会自然消失，
 * 且自身不会掉落 {@code leaf_circlet}。
 */
public class EntityNabiSlime extends SlimeEntity {

    public EntityNabiSlime(EntityType<? extends SlimeEntity> entityType, World world) {
        super(entityType, world);
    }

    @Override
    protected void initGoals() {
        super.initGoals();
        // 对应 1.12.2 的 targetTasks.taskEntries.clear()
        this.targetSelector.clear(goal -> true);
    }

    @Override
    protected boolean makesJumpSound() {
        return false;
    }

    @Override
    public void playSound(SoundEvent sound, float volume, float pitch) {
        // 对应 1.12.2 的 getJumpSound() / getSquishSound() 返回 null；
        // 1.21.1 若直接返回 null 会在网络发包阶段 NPE，因此在 playSound 处拦截。
        if (sound == null || sound == getJumpSound() || sound == getSquishSound()) {
            return;
        }
        super.playSound(sound, volume, pitch);
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }
}
