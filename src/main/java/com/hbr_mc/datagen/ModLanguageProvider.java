package com.hbr_mc.datagen;

import com.hbr_mc.block.ModBlocks;
import com.hbr_mc.item.ModItems;
import net.fabricmc.fabric.api.datagen.v1.FabricDataOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider;
import net.minecraft.registry.RegistryWrapper;

import java.util.concurrent.CompletableFuture;

public class ModLanguageProvider extends FabricLanguageProvider {
    public ModLanguageProvider(FabricDataOutput output, CompletableFuture<RegistryWrapper.WrapperLookup> registriesFuture) {
        super(output, registriesFuture);
    }

    @Override
    public void generateTranslations(RegistryWrapper.WrapperLookup registryLookup, TranslationBuilder translationBuilder) {
        translationBuilder.add(ModItems.BRAVE_BLUE, "Brave Blue (Attack or Music)");
        translationBuilder.add(ModItems.BRAVE_BLUE_S, "Brave Blue S");
        translationBuilder.add(ModItems.BRAVE_BLUE_SS, "Brave Blue SS");

        translationBuilder.add(ModItems.RAPID_FIRE, "Rapid Fire");
        translationBuilder.add(ModItems.RAPID_FIRE_S, "Rapid Fire S");
        translationBuilder.add(ModItems.RAPID_FIRE_SS, "Rapid Fire SS");

        translationBuilder.add(ModItems.RAW_CRYSTAL, "Raw Crystal");
        translationBuilder.add(ModItems.CRYSTAL_LOTTERY, "Crystal Lottery");
        translationBuilder.add(ModItems.ONION, "Onion");

        translationBuilder.add(ModItems.LOTTERY, "Lottery Ticket");
        translationBuilder.add(ModItems.GEM_R, "Ruby");
        translationBuilder.add(ModItems.GEM_Y, "Topaz");
        translationBuilder.add(ModItems.GEM_U, "Sapphire");
        translationBuilder.add(ModItems.GEM_W, "Pearl");
        translationBuilder.add(ModItems.GEM_B, "Onyx");
        translationBuilder.add(ModItems.GEM_AMBER, "Jade Amber");
        translationBuilder.add(ModItems.BOOST_1_A, "Boost Material (Slash)");
        translationBuilder.add(ModItems.BOOST_1_B, "Boost Material (Shoot)");
        translationBuilder.add(ModItems.BOOST_1_C, "Boost Material (Smash)");
        translationBuilder.add(ModItems.GEM_DROPLET, "Sol Droplet");
        translationBuilder.add(ModItems.SHARD_SS, "SS Universal Shard");
        translationBuilder.add(ModItems.XP_ITEM_1, "Exp Book");
        translationBuilder.add(ModItems.XP_ITEM_2, "Exp Book II");
        translationBuilder.add(ModItems.LEAF_CIRCLET, "Leaf Circlet");
        translationBuilder.add(ModItems.ACCURATE_SPAWNER, "Spawn Attr=%s");

        translationBuilder.add(ModItems.CANCER_HELMET, "Cancer Helmet");
        translationBuilder.add(ModItems.CANCER_CHESTPLATE, "Cancer Chestplate");
        translationBuilder.add(ModItems.CANCER_LEGGINGS, "Cancer Leggings");
        translationBuilder.add(ModItems.CANCER_BOOTS, "Cancer Boots");

        // 物品说明行：客户端 ItemDescTooltips 读取 "<翻译键>.desc"，有译文才显示。
        translationBuilder.add("item.hbr_mc.lottery.desc", "Consume to get a random Seraph.");
        translationBuilder.add("item.hbr_mc.boost_1_a.desc", "Craft with a Seraph to boost it. Only works from the 9th boost onward.");
        translationBuilder.add("item.hbr_mc.boost_1_b.desc", "Craft with a Seraph to boost it. Only works from the 9th boost onward.");
        translationBuilder.add("item.hbr_mc.boost_1_c.desc", "Craft with a Seraph to boost it. Only works from the 9th boost onward.");
        translationBuilder.add("item.hbr_mc.xp_item_1.desc", "Craft with a Seraph to give it a little XP.");
        translationBuilder.add("item.hbr_mc.xp_item_2.desc", "Craft with a Seraph to give it a good amount of XP.");
        translationBuilder.add("item.hbr_mc.shard_ss.desc", "Shard + A-rank Seraph = SS, stats preserved.");
        translationBuilder.add("item.hbr_mc.crystal_lottery.desc", "Combine 3x2 to get a lottery ticket.");
        translationBuilder.add("item.hbr_mc.leaf_circlet.desc", "If you die while this is on your offhand...");

        translationBuilder.add(ModBlocks.CRYSTAL_ORE, "Free Crystal Ore");
        translationBuilder.add(ModBlocks.DEEPSLATE_CRYSTAL_ORE, "Deepslate Free Crystal Ore");
        translationBuilder.add(ModBlocks.ENERGY_ORE, "Energy Ore");
        translationBuilder.add(ModBlocks.CANCER_CARPET, "Cancer Carpet");
        translationBuilder.add("block.hbr_mc.cancer_carpet.desc", "Cheap carpet. Used to disable mob spawning, especially cancers.");
        translationBuilder.add(ModBlocks.RANDOM_DROP_BASIC, "Some Loot");
        translationBuilder.add("block.hbr_mc.random_1.desc", "Break it to get random things.");
        translationBuilder.add(ModBlocks.HEAL_STASH, "Heal Stash");
        translationBuilder.add("block.hbr_mc.heal_stash.desc",
                "Right click: heal 5 HP, fully repair your Seraph and reset its skill uses. One use only.");
        translationBuilder.add(ModBlocks.HEAL_STASH_PERMA, "Heal Stash Perma");
        translationBuilder.add("block.hbr_mc.heal_stash_perma.desc",
                "Right click: heal 99 HP, fully repair your Seraph and reset its skill uses. Reusable.");
        translationBuilder.add("entity.hbr_mc.c_slasher", "Slasher");
        translationBuilder.add("entity.hbr_mc.c_crest_hopper", "CrestHopper");
        translationBuilder.add("entity.hbr_mc.c_small_hopper", "SmallHopper");
        translationBuilder.add("entity.hbr_mc.c_doll", "Doll");
        translationBuilder.add("entity.hbr_mc.c_marionette", "Marionette");
        translationBuilder.add("entity.hbr_mc.nabi", "Nabi");

        // 刷怪蛋（放在「红烧天堂 刷怪蛋」页）
        translationBuilder.add(ModItems.C_SLASHER_SPAWN_EGG, "Slasher Spawn Egg");
        translationBuilder.add(ModItems.C_CREST_HOPPER_SPAWN_EGG, "CrestHopper Spawn Egg");
        translationBuilder.add(ModItems.C_SMALL_HOPPER_SPAWN_EGG, "SmallHopper Spawn Egg");
        translationBuilder.add(ModItems.C_DOLL_SPAWN_EGG, "Doll Spawn Egg");
        translationBuilder.add(ModItems.C_MARIONETTE_SPAWN_EGG, "Marionette Spawn Egg");

        translationBuilder.add("hbr_mc.advancements.root_main.title", "Heaven Burns Red");
        translationBuilder.add("hbr_mc.advancements.root_main.desc", "In Minecraft");
        translationBuilder.add("hbr_mc.advancements.kulu_baka.title", "Kulu Kulu Baka!!!");
        translationBuilder.add("hbr_mc.advancements.kulu_baka.desc", "Attack another player with your seraph");
        translationBuilder.add("hbr_mc.advancements.kula.title", "Kula!!!");
        translationBuilder.add("hbr_mc.advancements.kula.desc",
                "[Spoiler]No, no! I just wanted to know if my pals were alive!");
        translationBuilder.add("hbr_mc.msg.bonus_for_advancements", "Obtained %s crystal(s)");

        translationBuilder.add("itemGroup.hbr_mc.tab_1", "Heaven Burns Red");
        translationBuilder.add("itemGroup.hbr_mc.tab_2", "Heaven Burns Red Spawn");
    }
}
