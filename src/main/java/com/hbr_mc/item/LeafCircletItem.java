package com.hbr_mc.item;

import com.hbr_mc.HBR_MC;
import net.minecraft.component.type.AttributeModifierSlot;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.Equipment;
import net.minecraft.item.Item;

/**
 * 花环，对应 1.12.2 的 {@code items/ItemCirclet}。
 *
 * <ul>
 *   <li>可佩戴在头部槽位（实现 {@link Equipment} 返回 {@link EquipmentSlot#HEAD}）；</li>
 *   <li>位于头部或副手槽位时提供 {@code +1} 幸运（对应 1.12.2 的 {@code getAttributeModifiers}）；</li>
 *   <li>实现 {@link ISpoiler}：关闭剧透配置时提示框内容会被混淆；</li>
 *   <li>掉落与死亡触发 {@code EntityNabiSlime} 的逻辑见 {@link com.hbr_mc.event.LeafCircletEvents}。</li>
 * </ul>
 */
public class LeafCircletItem extends Item implements Equipment, ISpoiler {

    public LeafCircletItem(Settings settings) {
        super(settings.attributeModifiers(createAttributeModifiers()));
    }

    @Override
    public EquipmentSlot getSlotType() {
        return EquipmentSlot.HEAD;
    }

    public static AttributeModifiersComponent createAttributeModifiers() {
        return AttributeModifiersComponent.builder()
                .add(EntityAttributes.GENERIC_LUCK,
                        new EntityAttributeModifier(
                                HBR_MC.id("leaf_circlet_head_luck"),
                                1.0D,
                                EntityAttributeModifier.Operation.ADD_VALUE),
                        AttributeModifierSlot.HEAD)
                .add(EntityAttributes.GENERIC_LUCK,
                        new EntityAttributeModifier(
                                HBR_MC.id("leaf_circlet_offhand_luck"),
                                1.0D,
                                EntityAttributeModifier.Operation.ADD_VALUE),
                        AttributeModifierSlot.OFFHAND)
                .build();
    }
}
