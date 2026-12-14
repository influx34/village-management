package tr.belediye;

import java.math.BigInteger;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** One physical stack, with its monetary amount serialized independently of vanilla's byte count. */
public final class CoinItem extends Item {
    private static final BigInteger HUNDRED=BigInteger.valueOf(100);
    public CoinItem(){super(new Properties().stacksTo(1));}
    public static BigInteger amount(ItemStack stack) {
        if (!stack.is(Belediye.COIN)) return BigInteger.ZERO;
        if(stack.getTag()==null || !stack.getTag().contains("Coins")) return HUNDRED;
        byte[] serialized=stack.getTag().getByteArray("Coins");
        return serialized.length==0 ? BigInteger.ZERO : new BigInteger(serialized).max(BigInteger.ZERO);
    }
    public static ItemStack coins(long amount) {
        if(amount<=0) return ItemStack.EMPTY;
        var stack=new ItemStack(Belediye.COIN);
        set(stack,BigInteger.valueOf(amount));
        return stack;
    }
    private static void set(ItemStack stack,BigInteger n) {
        if(n.signum()==0) stack.setCount(0);
        else stack.getOrCreateTag().putByteArray("Coins",n.toByteArray());
    }
    public static ItemStack creditedCopy(ItemStack existing,long reward) {
        if (existing.isEmpty()) return coins(reward);
        if (!existing.is(Belediye.COIN) || reward<=0) throw new IllegalArgumentException("Invalid coin credit");
        var updated=existing.copy();
        set(updated,amount(existing).add(BigInteger.valueOf(reward)));
        return updated;
    }
    public static boolean merge(ItemStack target,ItemStack source) {
        if(target==source || !target.is(Belediye.COIN) || !source.is(Belediye.COIN)) return false;
        set(target,amount(target).add(amount(source)));
        source.setCount(0);
        return true;
    }
    @Override public Component getName(ItemStack stack) {
        return Component.literal(amount(stack)+" ").append(Component.translatable(getDescriptionId()));
    }
    @Override public void inventoryTick(ItemStack stack,Level level,Entity owner,int slot,boolean selected) {
        if(level.isClientSide || !(owner instanceof Player p)) return;
        for(var first:p.getInventory().items) {
            if(first==stack) break;
            if(first.is(this)) {
                set(first,amount(first).add(amount(stack)));
                stack.setCount(0);p.getInventory().setChanged();break;
            }
        }
    }
    @Override public boolean overrideStackedOnOther(ItemStack carried,Slot slot,ClickAction click,Player player) {
        if(!slot.mayPlace(carried) || !slot.allowModification(player)) return false;
        if(click==ClickAction.PRIMARY && merge(slot.getItem(),carried)){slot.setChanged();return true;}
        if(click!=ClickAction.SECONDARY) return false;
        var target=slot.getItem();
        if(!target.isEmpty() && !target.is(this)) return false;
        var n=amount(carried);
        var part=n.add(BigInteger.ONE).shiftRight(1);
        var next=coins(1);
        set(next,amount(target).add(part));slot.set(next);set(carried,n.subtract(part));
        return true;
    }
    public static BigInteger balance(Player p) {
        var inv=p.getInventory();var total=BigInteger.ZERO;
        for(int i=0;i<inv.getContainerSize();i++) total=total.add(amount(inv.getItem(i)));
        return total;
    }
    public static boolean pay(Player p,long cost) {
        if(cost<0) throw new IllegalArgumentException("Negative payment");
        var left=BigInteger.valueOf(cost);
        if(balance(p).compareTo(left)<0) return false;
        var inv=p.getInventory();
        for(int i=0;i<inv.getContainerSize() && left.signum()>0;i++) {
            var stack=inv.getItem(i);
            if(!stack.is(Belediye.COIN)) continue;
            var n=amount(stack);var used=n.min(left);
            set(stack,n.subtract(used));left=left.subtract(used);
        }
        inv.setChanged();return true;
    }
    public static boolean credit(Player p,long value) {
        if(value<=0) return value==0;
        for(int slot=0;slot<p.getInventory().getContainerSize();slot++) {
            var s=p.getInventory().getItem(slot);
            if(!s.is(Belediye.COIN)) continue;
            set(s,amount(s).add(BigInteger.valueOf(value)));p.getInventory().setChanged();return true;
        }
        return p.getInventory().add(coins(value));
    }
}
