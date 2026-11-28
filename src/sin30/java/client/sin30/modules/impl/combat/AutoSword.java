package client.sin30.modules.impl.combat;

import com.google.common.collect.Multimap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.AttackEntityEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;





public class AutoSword extends Module {
    public AutoSword() {
        super("AutoSword", Category.COMBAT);
    }

    @EventTarget
    public void onAttack(AttackEntityEvent event) {
        if (event.isCancelled() || mc.player == null || event.entity() == null) return;

        LivingEntity target = event.entity() instanceof LivingEntity living ? living : null;
        Item heldItem = mc.player.getMainHandItem().getItem();
        int bestSlot;

        
        
        
        if (heldItem instanceof SwordItem) {
            bestSlot = this.findBestWeapon(target, true);
        } else if (heldItem instanceof AxeItem) {
            bestSlot = this.findBestWeapon(target, false);
        } else {
            
            
            bestSlot = this.findBestWeapon(target, true);
            if (bestSlot == -1) bestSlot = this.findBestWeapon(target, false);
        }

        if (bestSlot == -1) bestSlot = findKnockbackItem();
        if (bestSlot != -1 && bestSlot != mc.player.getInventory().selected) {
            
            
            mc.player.getInventory().selected = bestSlot;
            client.sin30.utils.game.PlayerUtil.sendCarriedItem();
        }
    }

    private int findBestWeapon(LivingEntity target, boolean sword) {
        int bestSlot = -1;
        double bestDamage = Double.NEGATIVE_INFINITY;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = mc.player.getInventory().getItem(slot);
            Item item = stack.getItem();
            if (sword ? !(item instanceof SwordItem) : !(item instanceof AxeItem)) continue;
            double damage = this.getAttackDamage(stack, target);
            if (damage > bestDamage) {
                bestDamage = damage;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    private int findKnockbackItem() {
        int bestSlot = -1;
        int bestKnockback = -1;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = mc.player.getInventory().getItem(slot);
            Item item = stack.getItem();
            if ((item != Items.STICK && item != Items.SLIME_BALL) || !stack.isEnchanted()) continue;
            int knockback = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.KNOCKBACK, stack);
            if (knockback > bestKnockback) {
                bestKnockback = knockback;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    private double getAttackDamage(ItemStack stack, LivingEntity target) {
        double base = mc.player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
        double addition = 0.0;
        double multiplyBase = 0.0;
        double multiplyTotal = 1.0;
        Multimap<Attribute, AttributeModifier> modifiers = stack.getAttributeModifiers(EquipmentSlot.MAINHAND);
        for (AttributeModifier modifier : modifiers.get(Attributes.ATTACK_DAMAGE)) {
            switch (modifier.getOperation()) {
                case ADDITION -> addition += modifier.getAmount();
                case MULTIPLY_BASE -> multiplyBase += modifier.getAmount();
                case MULTIPLY_TOTAL -> multiplyTotal *= 1.0 + modifier.getAmount();
            }
        }
        double damage = (base + addition) * (1.0 + multiplyBase) * multiplyTotal;
        if (target != null) {
            damage += EnchantmentHelper.getDamageBonus(stack, target.getMobType());
        }
        return damage;
    }
}
