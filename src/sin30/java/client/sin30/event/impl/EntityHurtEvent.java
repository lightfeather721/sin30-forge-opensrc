package client.sin30.event.impl;
import client.sin30.event.EventMarker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
public record EntityHurtEvent(LivingEntity entity, DamageSource damageSource, float amount) implements EventMarker {}
