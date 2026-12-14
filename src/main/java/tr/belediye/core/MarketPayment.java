package tr.belediye.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import tr.belediye.core.VillageEconomy.Coin;

/** Physical checkout. Only the net payment is kept in escrow after change has been returned. */
public final class MarketPayment {
    private final int amount;
    private MarketPayment(int amount){this.amount=amount;}
    static MarketPayment single(Item item,int n){return new MarketPayment(Math.multiplyExact(n,Coin.of(item).units));}
    int get(Coin coin){return coin==Coin.MINT?amount:0;}
    static final String SAME_COIN="Madeni para kendisiyle değiştirilemez.";
    boolean returnsSameCoin(Item product){return product==Coin.MINT.item;}
    CompoundTag save(){var tag=new CompoundTag();tag.putInt(Coin.MINT.key,amount);return tag;}
    static MarketPayment read(CompoundTag tag){
        long n=0;
        for(var c:Coin.values()) n+=Math.max(0,tag.getInt(c.key))*(long)c.units;
        return new MarketPayment(Math.toIntExact(n));
    }
    public static int available(Player p,Item ignored){return tr.belediye.CoinItem.balance(p).min(java.math.BigInteger.valueOf(Integer.MAX_VALUE)).intValue();}
    public record Preview(boolean payable,String description) {}
    public static String preview(Player p,Item currency,int price,String pref,ItemStack reward){return checkoutPreview(p,currency,price,pref,reward,null).description();}
    public static Preview checkoutPreview(Player p,Item currency,int price,String pref,ItemStack reward){return checkoutPreview(p,currency,price,pref,reward,null);}
    public static Preview checkoutPreview(Player p,Item currency,int price,String pref,ItemStack reward,Item product){
        boolean ok=plan(p,Coin.of(currency),price,pref,reward)!=null;
        return new Preview(ok,ok?"Envanterinden ödenir.":"Madeni paranı ve envanterindeki yeri kontrol et.");
    }
    static MarketPayment plan(Player p,Coin currency,int price,Coin ignored,ItemStack reward){return plan(p,currency,price,"",reward);}
    static MarketPayment plan(Player p,Coin currency,int price,String ignored,ItemStack reward){
        if(price<=0)return null;
        var payment=single(currency.item,price);
        if(available(p,Coin.MINT.item)<payment.amount)return null;
        if(!reward.isEmpty() && !VillageService.canReceive(p,reward)){
            int left=payment.amount;
            boolean freed=false;
            for(var s:p.getInventory().items) if(s.is(Coin.MINT.item)){
                if(tr.belediye.CoinItem.amount(s).compareTo(java.math.BigInteger.valueOf(left))<=0)freed=true;
                break;
            }
            if(!freed)return null;
        }
        return payment;
    }
    void take(ServerPlayer p){if(!tr.belediye.CoinItem.pay(p,amount))throw new IllegalStateException("Insufficient coins");}
    long settle(VillageData data,VillageData.Resident r,String hall){return VillageEconomy.receive(data,r,Coin.MINT.item,amount,hall);}
    void refundTo(List<ItemStack> queue){if(amount>0)queue.add(tr.belediye.CoinItem.coins(amount));}
    void refund(VillageData data,UUID buyer){refundTo(data.refunds.computeIfAbsent(buyer,k->new ArrayList<>()));}
}
