package net.nekoyuni.SimpleEnemyMod.item;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import net.nekoyuni.SimpleEnemyMod.match.SearchAndDestroyManager;

import java.util.List;

public class MatchBombToolItem extends Item {
    private static final String DEFUSING_TAG = "df_defusing";

    public MatchBombToolItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!SearchAndDestroyManager.canInteract(player)) {
            return InteractionResultHolder.pass(stack);
        }
        stack.getOrCreateTag().putBoolean(DEFUSING_TAG,
                SearchAndDestroyManager.shouldDefuse(player));
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 100;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.simpleenemymod.match_bomb_tool.tooltip"));
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity livingEntity) {
        if (!level.isClientSide && livingEntity instanceof Player player) {
            SearchAndDestroyManager.completeInteraction(player, stack.getOrCreateTag().getBoolean(DEFUSING_TAG));
        }
        stack.removeTagKey(DEFUSING_TAG);
        return stack;
    }
}
