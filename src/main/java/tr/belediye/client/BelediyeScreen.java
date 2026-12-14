package tr.belediye.client;

import static tr.belediye.client.VillageLabels.tr;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;
import tr.belediye.core.MarketPayment;
import tr.belediye.core.MerchantParcel;
import tr.belediye.core.VillageCatalog;
import tr.belediye.core.VillageEconomy;

final class BelediyeScreen extends Screen {
    private enum Page { HOME, SELL, ORDERS, SUMMON, ASSIGN, ROLES, RESIDENT, WORK, MINE_PRODUCTS, CROPS, SPECIES, HERD_TARGETS, HERD_TARGET, INVENTORY, BOOKS, CONFIRM,
                        TREASURY, WITHDRAW, STOCK, TAXES, EQUIPMENT, DISCOVERIES, WORK_OVERVIEW, QUICK_SELL, SALE_AMOUNT }
    private JsonObject saleStack;
    private static final int PAPER = 0xffefe3c8, INK = 0xff342c23, MUTED = 0xff655743;
    private static final int GREEN = 0xff264839, GOLD = 0xffaf8951, BORDER = 0xff937c56;
    private static final int ROW_HEIGHT = 24;

    private record Entry(String icon, String title, String detail, boolean enabled, Runnable choose, Decision order) {
        Entry(String icon,String title,String detail,boolean enabled,Runnable choose) {
            this(icon,title,detail,enabled,choose,null);
        }
    }
    private record Decision(Page parent, String title, String icon, String detail, String note,
                            String action, String target, String value) {}
    private int selectedQuantity=1;
    private Button submitOrder;
    private VillageCatalog.Offer selectedOffer;
    private VillageCatalog.Quote orderQuote;
    private int copperDue;
    private String checkoutSummary = "";
    private List<FormattedCharSequence> paymentLines = List.of();
    private int paymentRefreshTicks;

    private JsonObject data;
    private JsonObject taxReport;
    private JsonObject workReport;
    private final java.util.Map<String,Integer> shownOre = new java.util.HashMap<>();
    private Page page;
    private Decision decision;
    private JsonObject chosenResident;
    private int left, top, panelWidth, panelHeight, listY, footerY, noticeY, pageIndex, pageCount;
    private String heading, subheading, emptyText = "";
    private String bookSearch = "";
    private String selectedCurrency = "";
    private int rankFilter;
    private EditBox bookField;
    private EditBox herdField;
    private String herdSpecies="";
    private int herdRefreshTicks;
    private EditBox catalogField;
    private EditBox mineProductField;
    private List<FormattedCharSequence> messageLines = List.of();
    private List<FormattedCharSequence> warningLines = List.of();
    private String confirmationWarning = "";
    private int pendingTicks;
    private int browseTicks;
    private int overviewRefreshTicks;
    private int residentRefreshTicks;

    BelediyeScreen(JsonObject data) {
        super(Component.literal(tr("ui.management")));
        this.data = data;
        page = "treasury".equals(string(data,"view")) ? Page.TREASURY : hall(data) ? Page.HOME : Page.RESIDENT;
    }

    private static boolean hall(JsonObject data) {
        return "hall".equals(string(data, "view"));
    }

    boolean isSameContext(JsonObject next) {
        String context = string(data, "context");
        return !context.isEmpty() && context.equals(string(next, "context"));
    }

    void update(JsonObject next) {
        if(next.has("rosterLive")) {
            var roster=next.getAsJsonArray("rosterLive");
            if((page==Page.ASSIGN || page==Page.SUMMON) && !roster.equals(data.get("residents"))) {
                data.add("residents",roster);
                rebuildWidgets();
            }
            return;
        }
        if(next.has("residentLive")) {
            var live=next.getAsJsonObject("residentLive");
            if(data.has("merchantQuote") && live.has("merchantQuote") && (!string(data,"merchantQuote").equals(string(live,"merchantQuote"))
                    || longValue(data,"merchantBalance")!=longValue(live,"merchantBalance"))) {
                if(pendingTicks==0) send("refresh","","");
                return;
            }
            if(page!=Page.RESIDENT && page!=Page.WORK && !merchantCatalogOpen()) return;
            var fields=next.getAsJsonObject("residentLive");
            if(!string(data,"id").equals(string(fields,"id")) || !string(data,"roleId").equals(string(fields,"roleId"))) return;
            var work=fields.remove("work");
            boolean changed=merge(data,fields);
            if(work!=null && data.has("work")) changed|=merge(data.getAsJsonObject("work"),work.getAsJsonObject());
            if(changed) rebuildWidgets();
            return;
        }
        if(next.has("herd")) {
            JsonObject work=data.getAsJsonObject("work");
            if(work==null || !work.has("species")) return;
            boolean changed=merge(work,next.getAsJsonObject("herd"));
            if(changed && (page==Page.SPECIES || page==Page.HERD_TARGETS)) rebuildWidgets();
            return;
        }
        if (next.has("sharedCatalog")) {
            data.add("catalog",next.getAsJsonArray("sharedCatalog"));
            if (page==Page.ORDERS || page==Page.DISCOVERIES) {
                boolean searching=catalogField!=null && getFocused()==catalogField;
                rebuildWidgets();
                if (searching) setFocused(catalogField);
            }
            return;
        }
        boolean awaitingReply=pendingTicks>0;
        pendingTicks = 0;
        if (next.has("workReport")) {
            var incoming=next.getAsJsonObject("workReport");
            overviewRefreshTicks=40;
            if(!awaitingReply && incoming.equals(workReport)) return;
            workReport=incoming;
            if (page == Page.WORK_OVERVIEW) {
                rebuildWidgets();
                if (integer(workReport, "size") != overviewPageSize()) requestOverview(0);
            }
            return;
        }
        if (next.has("taxReport")) {
            taxReport = next.getAsJsonObject("taxReport");
            rebuildWidgets();
            return;
        }
        boolean repriced=data.has("merchantQuote") && !string(data,"merchantQuote").equals(string(next,"merchantQuote"));
        data = next;
        if(repriced && (page==Page.SALE_AMOUNT || page==Page.CONFIRM && decision.parent()==Page.QUICK_SELL)) open(Page.QUICK_SELL);
        if ((page==Page.ORDERS || (page==Page.CONFIRM && selectedOffer!=null)) && !data.has("catalog")) {
            open(Page.RESIDENT);
            return;
        }
        if(page==Page.WORK && !next.has("work")) {page=Page.RESIDENT;pageIndex=0;}
        if (page == Page.MINE_PRODUCTS && (!next.has("work") || !next.get("work").isJsonObject()
                || !next.getAsJsonObject("work").has("mineProducts"))) {
            page = Page.RESIDENT;
            pageIndex = 0;
        }
        if (chosenResident != null) {
            chosenResident = rows("residents").stream().filter(row -> string(row, "id")
                    .equals(string(chosenResident, "id"))).findFirst().orElse(null);
            if (chosenResident == null && (page == Page.ROLES || (page == Page.CONFIRM && decision.parent() == Page.ROLES)))
                page = Page.ASSIGN;
        }
        EditBox editing = isCheckout() && getFocused() instanceof EditBox field ? field : null;
        rebuildWidgets();
        if (editing != null && children().contains(editing)) setFocused(editing);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private static boolean merge(JsonObject destination,JsonObject updates) {
        boolean changed=false;
        for(var entry:updates.entrySet()) {
            if(!entry.getValue().equals(destination.get(entry.getKey()))) {
                destination.add(entry.getKey(),entry.getValue());changed=true;
            }
        }
        return changed;
    }

    @Override
    public void tick() {
        if (isCheckout() && --paymentRefreshTicks <= 0) {
            refreshOrderQuote();
            paymentRefreshTicks = 20;
        }
        boolean merchantPage=data.has("merchantQuote") && (page==Page.INVENTORY || page==Page.QUICK_SELL || page==Page.SALE_AMOUNT || page==Page.CONFIRM);
        if(page==Page.RESIDENT || page==Page.WORK || merchantCatalogOpen() || merchantPage || page==Page.ASSIGN || page==Page.SUMMON) {
            if(pendingTicks==0 && --residentRefreshTicks<=0) {
                residentRefreshTicks=40;
                if(page==Page.RESIDENT || page==Page.WORK || merchantCatalogOpen() || merchantPage)
                    BelediyeClient.send("residentLive",string(data,"roleId"),Integer.toString(integer(data,"level")));
                else BelediyeClient.send("rosterLive","","");
            }
        } else {
            residentRefreshTicks=0;
        }
        if(page==Page.WORK_OVERVIEW && workReport!=null && pendingTicks==0 && --overviewRefreshTicks<=0) {
            overviewRefreshTicks=40;
            BelediyeClient.send("workOverview",Integer.toString(pageIndex),Integer.toString(overviewPageSize()));
        }
        if(page==Page.BOOKS || page==Page.CONFIRM && decision.parent()==Page.BOOKS) {
            if(browseTicks--<=0) {
                BelediyeClient.send("browseBooks","","");
                browseTicks=19;
            }
        } else browseTicks=0;
        if (pendingTicks > 0 && --pendingTicks == 0) rebuildWidgets();
        if((page==Page.SPECIES || page==Page.HERD_TARGETS) && pendingTicks==0 && --herdRefreshTicks<=0) {
            herdRefreshTicks=40;
            BelediyeClient.send("herdRefresh","","");
        }
    }

    @Override
    protected void init() {
        panelWidth = Math.min(420, width - 12);
        panelHeight = Math.min(252, height - 10);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        footerY = top + panelHeight - 25;
        listY = top + 47;
        String message = string(data, "notice");
        if (message.isEmpty()) message = string(data, "message");
        if (page == Page.WORK_OVERVIEW) message = "";
        if (isCheckout()) message = "";
        if (page == Page.TAXES) {
            message = taxReport != null && flag(taxReport, "legacyHistory")
                    ? tr("ui.tax_start") : "";
        }
        messageLines = font.split(Component.literal(message), panelWidth - 24);
        noticeY = footerY - (message.isEmpty() ? 3 : 6 + Math.min(messageLines.size(), 3) * 10);
        // Keep product rows in place when the server acknowledges a toggle or refresh.
        if (page == Page.MINE_PRODUCTS) noticeY = Math.min(noticeY, footerY - 16);
        pageCount = 1;
        emptyText = "";
        warningLines = List.of();
        confirmationWarning = "";
        switch (page) {
            case HOME -> home();
            case SELL -> sell();
            case QUICK_SELL, SALE_AMOUNT -> quickSell();
            case ORDERS, DISCOVERIES -> orders();
            case SUMMON, ASSIGN -> residents();
            case ROLES -> roles();
            case RESIDENT -> resident();
            case EQUIPMENT -> equipment();
            case WORK -> work();
            case MINE_PRODUCTS -> mineProducts();
            case CROPS -> crops();
            case SPECIES, HERD_TARGETS -> species();
            case HERD_TARGET -> herdTarget();
            case INVENTORY -> inventory();
            case BOOKS -> books();
            case CONFIRM -> confirmation();
            case TREASURY -> treasury();
            case WITHDRAW -> withdraw();
            case STOCK -> stock();
            case TAXES -> taxes();
            case WORK_OVERVIEW -> overview();
        }
        footer();
    }

    private void home() {
        heading = tr("ui.hall");
        subheading = tr("ui.residents", rows("residents").size());
        list(List.of(
                option("belediye:madeni_para",tr("ui.treasury"),tr("ui.treasury_hint"),()->send("openTreasury","","")),
                option("gold_ingot", tr("ui.sell_requests"), tr("ui.sell_hint"), () -> { open(Page.SELL); send("refresh","",""); }),
                option("book", tr("ui.discovery"), tr("ui.discovery_hint"), () -> open(Page.DISCOVERIES)),
                option("bell", tr("ui.summon"), tr("ui.summon_hint"), () -> open(Page.SUMMON)),
                option("smithing_table", tr("ui.assign"), tr("ui.assign_hint"), () -> open(Page.ASSIGN)),
                option("clock", tr("ui.jobs"), tr("ui.jobs_hint"), () -> {
                    workReport = null;
                    open(Page.WORK_OVERVIEW);
                    requestOverview(0);
                }),
                option("gold_ingot", tr("ui.taxes"), tr("ui.taxes_hint"), () -> {
                    taxReport = null;
                    page = Page.TAXES;
                    pageIndex = 0;
                    send("taxes", "", "");
                })
        ), "");
    }

    private int overviewPageSize() {
        return Math.max(1, Math.min(tr.belediye.core.WorkOverview.MAX_PAGE_SIZE, (noticeY - listY) / WorkCard.HEIGHT));
    }

    private void requestOverview(int index) {
        send("workOverview", Integer.toString(index), Integer.toString(overviewPageSize()));
    }

    private void overview() {
        heading = tr("ui.jobs");
        subheading = "";
        if (workReport == null) {
            emptyText = pendingTicks > 0 ? tr("ui.loading_jobs") : tr("ui.refresh_jobs");
            return;
        }
        int total = integer(workReport, "total"), attention = integer(workReport, "attention");
        subheading = tr("ui.jobs_summary", total, attention);
        pageIndex = integer(workReport, "page");
        pageCount = integer(workReport, "pages");
        if (total == 0) emptyText = tr("ui.empty_hall");
        int y = listY;
        for (var element : workReport.getAsJsonArray("rows")) {
            if (y + WorkCard.HEIGHT > noticeY) break;
            var row=element.getAsJsonObject();
            String worker=string(row,"id");
            var alerts=row.getAsJsonArray("oreAlerts");
            int count=alerts==null?0:alerts.size();
            int index=count==0?0:Math.floorMod(shownOre.getOrDefault(worker,0),count);
            String ore="";
            if(count>0) {
                var alert=alerts.get(index).getAsJsonObject();
                String id=string(alert,"ore");
                var key=ResourceLocation.tryParse(id);
                var pick=stack(string(alert,"pickaxe"));
                ore=(key==null?id:BuiltInRegistries.BLOCK.get(key).getName().getString())+" → "+
                        (pick.isEmpty()?tr("ui.special_pickaxe"):tr("ui.required", pick.getHoverName().getString()));
            }
            String title=join(string(row,"name"),string(row,"role"));
            if(count>1) title+=tr("ui.ore_counter")+(index+1)+"/"+count+" ›";
            var lines=new ArrayList<String>();
            lines.add(tr("ui.last_task")+string(row,"lastJob"));
            lines.add(tr("ui.goal")+string(row,"currentGoal"));
            if(!string(row,"waitReason").isBlank()) lines.add(tr("ui.waiting")+string(row,"waitReason"));
            if(!ore.isEmpty()) lines.add(tr("ui.ore")+ore);
            var card=new WorkCard(left+10,y,panelWidth-20,title,lines,string(row,"icon"),flag(row,"attention"),button->{
                if(count>1) {
                    shownOre.put(worker,(index+1)%count);
                    rebuildWidgets();
                }
            });
            card.active=count>1;
            addRenderableWidget(card);
            y+=WorkCard.HEIGHT;
        }
    }

    private static final class WorkCard extends Button {
        static final int HEIGHT=55;
        private final String title;
        private final List<String> lines;
        private final ItemStack icon;
        private final boolean attention;

        WorkCard(int x,int y,int width,String title,List<String> lines,String icon,boolean attention,OnPress click) {
            super(x,y,width,HEIGHT-2,Component.literal(title+"\n"+String.join("\n",lines)),click,DEFAULT_NARRATION);
            this.title=title;
            this.lines=lines;
            this.icon=stack(icon);
            this.attention=attention;
            Font font=Minecraft.getInstance().font;
            if(font.width(title)>width-27 || lines.stream().anyMatch(line->font.width(line)>width-29)) {
                setTooltip(Tooltip.create(getMessage()));
                setTooltipDelay(500);
            }
        }

        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float delta) {
            int x=getX(), y=getY(), w=getWidth();
            Font font=Minecraft.getInstance().font;
            g.fill(x,y,x+w,y+height,0xfff7eedb);
            g.renderOutline(x,y,w,height,attention?GOLD:0xffbba788);
            g.renderFakeItem(icon,x+3,y+2);
            g.drawString(font,fit(font,title,w-27),x+23,y+4,GREEN,false);
            int lineY=y+15;
            for(String line:lines) {
                g.drawString(font,fit(font,line,w-29),x+23,lineY,INK,false);
                lineY+=9;
            }
        }
    }

    @Override public void resize(Minecraft client, int width, int height) {
        super.resize(client, width, height);
        if (page == Page.WORK_OVERVIEW && workReport != null && integer(workReport, "size") != overviewPageSize())
            requestOverview(0);
    }

    private void taxes() {
        heading = tr("ui.taxes");
        subheading = tr("ui.paid_taxes");
        int x = left + 10, tableWidth = panelWidth - 20;
        addRenderableWidget(new TaxRow(x, listY, tableWidth, font,
                new String[]{tr("ui.villager"),tr("ui.coins_paid")},
                Component.literal(tr("ui.villager_coins")), true, false));
        listY += TaxRow.HEIGHT;
        if (taxReport == null) {
            emptyText = pendingTicks > 0 ? tr("ui.loading_taxes") : tr("ui.tax_retry");
            return;
        }
        JsonArray residents = taxReport.getAsJsonArray("rows");
        int perPage = Math.max(1, (noticeY - listY) / TaxRow.HEIGHT);
        pageCount = Math.max(1, (residents.size() + perPage - 1) / perPage);
        pageIndex = Math.min(pageIndex, pageCount - 1);
        if (residents.isEmpty()) emptyText = tr("ui.no_residents");
        int first = pageIndex * perPage;
        for (int i = first; i < Math.min(first + perPage, residents.size()); i++) {
            JsonObject resident = residents.get(i).getAsJsonObject();
            String name = string(resident, "name");
            if (!flag(resident, "active")) name += tr("ui.departed");
            String[] cells={name,number(longValue(resident,"mint"))};
            Component summary=Component.literal(name+" · "+coins(longValue(resident,"mint")));
            addRenderableWidget(new TaxRow(x, listY + (i - first) * TaxRow.HEIGHT, tableWidth, font, cells,
                    summary, false, (i & 1) != 0));
        }
    }

    private void sell() {
        heading=tr("ui.sell_requests");
        subheading=data.has("exchangeRates")?string(data,"exchangeRates"):tr("ui.fulfill");
        List<Entry> entries=new ArrayList<>();
        for(var row:rows("wishes")) {
            String item=string(row,"item");
            String name=BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(item)).getDescription().getString();
            entries.add(new Entry(item,string(row,"name")+" · "+integer(row,"count")+" × "+name,
                tr("ui.owned")+integer(row,"held")+tr("ui.reward")+string(row,"reward")+" · "+integer(row,"days")+tr("ui.days"),
                integer(row,"held")>=integer(row,"count"),()->send("sellWish",string(row,"resident"),string(row,"token"))));
        }
        list(entries,tr("ui.no_requests"));
    }

    private boolean merchantCatalogOpen() {
        return page==Page.ORDERS || (page==Page.CONFIRM && selectedOffer!=null);
    }

    private void quickSell() {
        heading=tr("ui.sell_merchant");
        var entries=new ArrayList<Entry>();
        if(page==Page.QUICK_SELL) {
            subheading=tr("ui.merchant_amount", coins(longValue(data,"merchantBalance")));
            for(var row:rows("quickSales")) {
                String id=string(row,"id");
                int durability=integer(row,"durability"),remaining=integer(row,"remaining");
                long payout=VillageCatalog.resalePayout(row,1);
                String condition=durability>0?tr("ui.durability")+remaining+"/"+durability:tr("ui.sale_count", integer(row,"count"));
                int room=integer(row,"room");
                long funds=longValue(data,"merchantBalance");
                boolean funded=funds>0 && funds>=payout;
                boolean belowCoin=payout==0 && VillageCatalog.resalePayout(row,Math.min(room,integer(row,"count")))==0;
                entries.add(new Entry(id,string(row,"name"),room==0?tr("ui.full"):belowCoin?tr("sale.below_coin"):!funded?tr("ui.insufficient"):tr("ui.unit_sale_price", condition, coins(payout)),
                        room>0 && funded && !belowCoin,()->{saleStack=row;open(Page.SALE_AMOUNT);}));
            }
            list(entries,tr("ui.no_goods"));
            return;
        }
        String id=string(saleStack,"id"),name=string(saleStack,"name");
        subheading=name+tr("ui.sale_quantity");
        for(int quantity=1;quantity<=Math.min(integer(saleStack,"room"),integer(saleStack,"count"));quantity++) {
            long payout=VillageCatalog.resalePayout(saleStack,quantity);
            if(payout==0) continue;
            if(longValue(data,"merchantBalance")==0 || payout>longValue(data,"merchantBalance")) break;
            String price=coins(payout);
            var decision=new Decision(Page.QUICK_SELL,quantity+" × "+name,id,price,
                    tr(saleStack.has("capN")?"ui.sale_capped":"ui.sale_info"),
                    "quickSell",id,string(saleStack,"selection")+":"+quantity);
            entries.add(option(id,tr("ui.sale_count", quantity),price,()->confirm(decision)));
        }
        list(entries,tr("ui.too_costly"));
    }

    private void orders() {
        heading = tr("ui.order");
        boolean ready = flag(data, "orderReady");
        int level = integer(data,"merchantLevel");
        String merchant = ready ? string(data,"nextMerchant")+tr("ui.level_short")+level+")" : "";
        String quote = string(data,"merchantQuote");
        int wait = integer(data, "nextAvailableSeconds");
        if (ready) subheading = merchant.isEmpty() ? tr("ui.order_hint") : tr("ui.order_merchant") + merchant;
        else if (wait > 0) subheading = tr("ui.next_delivery", duration(wait));
        else if (data.has("nextAvailableSeconds")) subheading = tr("ui.awaiting_pickup");
        else subheading = tr("ui.awaiting_merchant");
        List<Entry> entries = new ArrayList<>();
        boolean journal=page==Page.DISCOVERIES;
        if (journal) {
            heading=tr("ui.discovery");
            subheading=tr("ui.discovery_help");
        }
        if (catalogField==null) {
            catalogField=new EditBox(font,left+10,listY,panelWidth-20,18,Component.literal(tr("ui.find")));
            catalogField.setHint(Component.literal(tr("ui.find_hint")));
            catalogField.setMaxLength(64);
            catalogField.setResponder(query -> {pageIndex=0;rebuildWidgets();setFocused(catalogField);});
        }
        catalogField.setX(left+10);catalogField.setY(listY);catalogField.setWidth(panelWidth-20);
        addRenderableWidget(catalogField);listY+=22;
        String query=searchable(catalogField.getValue());
        for (JsonElement value:data.getAsJsonArray("catalog")) {
            String id=value.getAsString();
            var item=BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(id));
            String icon=BuiltInRegistries.ITEM.getKey(item).toString();
            var offer=marketOffer(id);
            String label=item.getDescription().getString();
            if (!query.isEmpty() && !searchable(label+" "+id.replace('_',' ')).contains(query)) continue;
            if (journal) {
                String availability=offer==null?tr("ui.discovery_only"):offer.librarianOnly()?tr("ui.librarian_only"):tr("ui.available");
                entries.add(new Entry(icon,label,availability,false,()->{}));
                continue;
            }
            if (offer==null || offer.librarianOnly()) continue;
            String details=join(tr("ui.full_price", number(offer.quote(1).price()), currency(offer.currency(),offer.quote(1).price()), duration(offer.deliveryTicks(level)/20)), VillageLabels.message(MerchantParcel.description(item)));
            Decision order=new Decision(Page.ORDERS,label,icon,details,
                    merchant.isEmpty() ? tr("ui.choose_merchant") : tr("ui.selected_merchant")+merchant,
                    "order",id,quote);
            entries.add(new Entry(icon,label,details,ready,()->confirm(order),order));
        }
        list(entries, !query.isEmpty()?tr("ui.no_match"):journal?tr("ui.no_discoveries"):tr("ui.sample"));
    }

    private void residents() {
        boolean summon = page == Page.SUMMON;
        heading = summon ? tr("ui.summon") : tr("ui.assign");
        subheading = summon ? tr("ui.summon_pick") : tr("ui.assign_pick");
        List<Entry> entries = new ArrayList<>();
        for (JsonObject row : rows("residents")) {
            String id = string(row, "id");
            String details = join(join(string(row, "role"), experience(row)), string(row, "status"));
            entries.add(option(string(row, "icon"), string(row, "name"), details, () -> {
                if (summon) send("summon", id, "");
                else {
                    chosenResident = row;
                    open(Page.ROLES);
                }
            }));
        }
        list(entries, tr("ui.no_adults"));
    }

    private void roles() {
        heading = tr("ui.profession");
        subheading = join(join(string(chosenResident, "name"), string(chosenResident, "role")), experience(chosenResident));
        String oldRole = string(chosenResident, "roleId");
        boolean firstAssignment = oldRole.isEmpty() || oldRole.equals("none") || oldRole.equals("unassigned");
        String price = firstAssignment ? tr("ui.fee") : tr("ui.change_fee");
        List<Entry> entries = new ArrayList<>();
        for (JsonObject row : rows("roles")) {
            String role = string(row, "id");
            String roleName = string(row, "name");
            String icon = string(row, "icon");
            boolean current = role.equals(oldRole);
            String materials = join(price,string(row,"equipment"));
            entries.add(new Entry(icon, roleName, current ? tr("ui.current_profession") : materials, !current, () -> {
                String person = string(chosenResident, "name"), target = string(chosenResident, "id");
                if (firstAssignment) {
                    confirm(new Decision(Page.ROLES, roleName, icon, materials,
                            person + tr("ui.assign_confirm"), "assign", target, role));
                } else {
                    String change = tr("ui.change_role", string(chosenResident,"role"), integer(chosenResident,"level"), roleName);
                    confirm(new Decision(Page.ROLES, change, icon, materials, person,
                            "reassign", target, oldRole + ">" + role));
                }
            }));
        }
        list(entries, tr("ui.no_profession"));
    }

    private void resident() {
        heading = string(data, "name");
        subheading = join(join(string(data,"role")+" ("+string(data,"wealth")+")", experience(data)), string(data, "status"));
        List<Entry> entries = new ArrayList<>();
        entries.add(option("bundle", tr("ui.inventory"), tr("ui.inventory_hint"), () -> open(Page.INVENTORY)));
        if (data.has("catalog") && "merchant".equals(string(data,"roleId"))) {
            entries.add(option("emerald",tr("ui.order"),tr("ui.offers"),() -> open(Page.ORDERS)));
            entries.add(option("belediye:madeni_para",tr("ui.sell_merchant"),tr("ui.merchant_amount", coins(longValue(data,"merchantBalance"))),()->{open(Page.QUICK_SELL);send("refresh","","");}));
        }
        if (data.has("work") && data.get("work").isJsonObject()) {
            entries.add(option(string(data, "icon"), tr("ui.work"), string(data.getAsJsonObject("work"), "status"),
                    () -> open(Page.WORK)));
        }
        if (!rows("books").isEmpty() || string(data, "roleId").equals("librarian")) {
            entries.add(option("enchanted_book", tr("ui.books"), tr("ui.books_hint"), () -> open(Page.BOOKS)));
        }
        if (flag(data, "canCollect")) {
            entries.add(option("chest", tr("ui.collect"), tr("ui.collect_hint"), () -> send("collect", string(data, "id"), "")));
        }
        if (data.has("requiredEquipment")) {
            String gear=string(data,"requiredEquipment");
            if(data.has("optionalEquipment")) gear+=tr("ui.optional")+string(data,"optionalEquipment");
            entries.add(option("smithing_table",tr("ui.gear"),gear,() -> open(Page.EQUIPMENT)));
            entries.add(new Entry("anvil",tr("ui.repair"),tr("ui.fee"),flag(data,"canRepair"),
                    () -> send("gearRepair","","")));
        }
        list(entries, "");
    }

    private void equipment() {
        heading = tr("ui.gear");
        subheading = string(data,"name") + tr("ui.gear_pick");
        List<Entry> options = new ArrayList<>();
        for (JsonObject item : rows("equipmentOptions")) {
            options.add(option(string(item,"icon"),string(item,"name"),string(item,"detail"),
                    () -> send("gearSwap",Integer.toString(integer(item,"slot")),string(item,"check"))));
        }
        list(options,tr("ui.no_gear"));
    }

    private static String experience(JsonObject person) {
        if (person == null || !person.has("level")) return "";
        int level = integer(person, "level");
        if (integer(person, "xpNeeded") <= 0) return tr("ui.level") + level + tr("ui.master");
        return tr("ui.level") + level + " · XP " + integer(person, "xp") + "/" + integer(person, "xpNeeded");
    }

    private void work() {
        JsonObject job = data.getAsJsonObject("work");
        heading = tr("ui.work");
        subheading = join(string(data,"name"), join(string(data, "role"), experience(data)));
        if (job == null) { list(List.of(), tr("ui.no_field_job")); return; }
        int seconds = integer(job, "remaining");
        boolean setup = flag(job, "marked") && flag(job, "chest");
        if (job.has("species") && integer(job,"speciesCount")==0) setup=false;
        boolean working = flag(job, "active");
        List<Entry> entries = new ArrayList<>();
        String time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        if (job.has("replant")) {
            boolean replant=flag(job,"replant");
            entries.add(new Entry("oak_sapling",replant?tr("ui.replant_on"):tr("ui.replant_off"),
                    replant?tr("ui.replant_disable"):tr("ui.replant_enable"),
                    flag(job,"maySetReplant"),()->send("workReplant",string(data,"id"),replant?"off":"on")));
        }
        entries.add(new Entry("clock", string(job, "status"), tr("ui.paid_time") + time, false, () -> {}));
        boolean hasDepot=flag(job,"chest");
        entries.add(new Entry("gold_ingot", tr("ui.pay"), hasDepot?tr("ui.shift_price"):tr("ui.depot_first"), setup || !hasDepot, () -> {
            if (!hasDepot) {
                send("workChest",string(data,"id"),"");
                return;
            }
            confirm(new Decision(Page.WORK, tr("ui.shift"), "gold_ingot", tr("ui.fee"),
                    tr("ui.shift_for", string(data,"name")), "workPay", string(data,"id"), ""));
        }));
        if (job.has("mineProducts")) entries.add(option("hopper", tr("ui.product_filter"),
                tr("ui.filter_hint"), () -> open(Page.MINE_PRODUCTS)));
        if (!flag(job,"autoArea")) entries.add(option("compass",tr("ui.area"),
                flag(job,"marked")?string(job,"area"):tr("ui.corners"), () -> send("workMark",string(data,"id"),"")));
        JsonArray depots=job.getAsJsonArray("depots");
        int count=depots==null ? 0 : depots.size();
        String depotDetail=count==1 ? tr("ui.assigned")+depots.get(0).getAsString()
                : count>1 ? tr("ui.assigned_count", count) : tr("ui.chest_hint");
        entries.add(option("chest",count>0?tr("ui.another_chest"):tr("ui.assign_chest"),depotDetail,()->send("workChest",string(data,"id"),"")));
        if (string(data,"roleId").equals("farmer")) entries.add(option("wheat_seeds",tr("ui.crop"),
                cropName(string(job,"crop")),()->open(Page.CROPS)));
        if (job.has("species")) entries.add(new Entry("shears",tr("ui.species"),
                integer(job,"speciesCount")+" / "+integer(job,"speciesLimit")+tr("ui.selected_species"),flag(job,"marked"),()->open(Page.SPECIES)));
        if (job.has("species")) entries.add(new Entry("wheat",tr("ui.herd_targets"),tr("ui.herd_hint"),
                integer(job,"speciesCount")>0,()->open(Page.HERD_TARGETS)));
        if (seconds > 0) {
            entries.add(option(working ? "red_dye" : "lime_dye", working ? tr("ui.pause") : tr("ui.resume"),
                    tr("ui.paid_hint"), () -> send(working ? "workStop" : "workResume", string(data, "id"), "")));
        }
        list(entries, "");
    }

    private void mineProducts() {
        JsonObject job = data.getAsJsonObject("work");
        JsonArray products = job.getAsJsonArray("mineProducts");
        String worker = string(data, "id");
        heading = string(data, "name") + tr("ui.filter_title");
        boolean editable = flag(job, "maySetMineProducts");
        int allWidth = font.width(tr("ui.select_all")) + 10;
        int noneWidth = font.width(tr("ui.clear")) + 10;
        int fieldWidth = panelWidth - 28 - allWidth - noneWidth;
        if (mineProductField == null) {
            mineProductField = new EditBox(font, left + 10, listY, fieldWidth, 18, Component.literal(tr("ui.products")));
            mineProductField.setHint(Component.literal(tr("ui.products_hint")));
            mineProductField.setMaxLength(128);
            mineProductField.setResponder(query -> { pageIndex = 0; rebuildWidgets(); setFocused(mineProductField); });
        }
        mineProductField.setX(left + 10);
        mineProductField.setY(listY);
        mineProductField.setWidth(fieldWidth);
        addRenderableWidget(mineProductField);
        int buttonX = left + 14 + fieldWidth;
        small(buttonX, listY, allWidth, tr("ui.select_all"), () -> send("workMineAll", worker, ""), editable && pendingTicks == 0)
                .setTooltip(Tooltip.create(Component.literal(tr("ui.keep_all"))));
        small(buttonX + allWidth + 4, listY, noneWidth, tr("ui.clear"), () -> send("workMineNone", worker, ""), editable && pendingTicks == 0)
                .setTooltip(Tooltip.create(Component.literal(tr("ui.drop_all"))));
        listY += 22;
        String query = searchable(mineProductField.getValue());
        int selected = 0;
        List<Entry> entries = new ArrayList<>();
        for (JsonElement element : products) {
            JsonObject product = element.getAsJsonObject();
            String id = string(product, "id");
            boolean collect = flag(product, "selected");
            if (collect) selected++;
            String name = BuiltInRegistries.ITEM.get(new ResourceLocation(id)).getDescription().getString();
            boolean match = query.isEmpty() || searchable(name + " " + id + " " + id.replace('_', ' ')).contains(query);
            String sourceName = "";
            if (product.has("ores")) for (JsonElement source : product.getAsJsonArray("ores")) {
                String oreId = source.getAsString();
                var block = BuiltInRegistries.BLOCK.get(new ResourceLocation(oreId));
                String label = block.getName().getString();
                boolean oreMatch = !query.isEmpty() && searchable(label + " " + oreId + " " + oreId.replace('_', ' ')).contains(query);
                if (sourceName.isEmpty() || oreMatch) sourceName = label;
                if (oreMatch) { match = true; break; }
            }
            if (!match) continue;
            String detail = collect ? tr("ui.selected") : tr("ui.ignored");
            if (!sourceName.isEmpty()) detail += " · " + sourceName;
            entries.add(new Entry(id, name, detail,
                    editable, () -> send(collect ? "workMineExclude" : "workMineInclude", worker, id)));
        }
        if (job.has("mineUnresolvedOres")) for (JsonElement source : job.getAsJsonArray("mineUnresolvedOres")) {
            String id = source.getAsString();
            var block = BuiltInRegistries.BLOCK.get(new ResourceLocation(id));
            String name = block.getName().getString();
            if (query.isEmpty() || searchable(name + " " + id + " " + id.replace('_', ' ')).contains(query))
                entries.add(new Entry(id, name, tr("ui.new_products"), false, () -> {}));
        }
        subheading = selected + " / " + products.size() + tr("ui.selected_products") + (editable ? "" : tr("ui.read_only"));
        entries.sort(java.util.Comparator.comparing(Entry::title, String.CASE_INSENSITIVE_ORDER));
        list(entries, tr("ui.no_products"));
    }

    private static String cropName(String id) {
        return switch(id) {
            case "wheat" -> tr("ui.wheat"); case "carrot" -> tr("ui.carrot"); case "potato" -> tr("ui.potato");
            case "beetroot" -> tr("ui.beetroot"); case "pumpkin" -> tr("ui.pumpkin"); case "melon" -> tr("ui.melon");
            case "auto","" -> tr("ui.auto");
            default -> {
                ResourceLocation key=ResourceLocation.tryParse(id);
                yield key==null?id:BuiltInRegistries.ITEM.getOptional(key).map(item->item.getDescription().getString()).orElse(id);
            }
        };
    }
    private void species() {
        boolean targets=page==Page.HERD_TARGETS;
        heading=targets?tr("ui.herd_targets"):tr("ui.species");
        JsonObject job=data.getAsJsonObject("work");
        if (job==null || !job.has("species")) {list(List.of(),tr("ui.no_pen"));return;}
        int count=integer(job,"speciesCount"), limit=integer(job,"speciesLimit");
        subheading=targets?tr("ui.herd_limit"):string(data,"name")+" · "+count+" / "+limit+tr("ui.selected_species");
        List<Entry> entries=new ArrayList<>();
        for (JsonElement value:job.getAsJsonArray("species")) {
            JsonObject row=value.getAsJsonObject();
            String id=string(row,"id");
            var key=ResourceLocation.tryParse(id);
            var type=key==null?java.util.Optional.<net.minecraft.world.entity.EntityType<?>>empty():BuiltInRegistries.ENTITY_TYPE.getOptional(key);
            var egg=type.map(net.minecraft.world.item.SpawnEggItem::byId);
            String icon=egg.map(item->BuiltInRegistries.ITEM.getKey(item).toString()).orElse("wheat");
            String name=type.filter(t->net.minecraft.client.resources.language.I18n.exists(t.getDescriptionId()))
                    .map(t->t.getDescription().getString()).orElse(id);
            boolean chosen=flag(row,"selected");
            if(targets) {
                if(chosen) {
                    int goal=integer(row,"target");
                    entries.add(new Entry(icon,name,tr("ui.in_pen")+integer(row,"population")+tr("ui.target")+(goal==0?tr("ui.no_target"):goal),
                            flag(job,"mayChooseSpecies"),()->{herdSpecies=id;herdField=null;open(Page.HERD_TARGET);}));
                }
                continue;
            }
            String details=chosen?(flag(row,"present")?tr("ui.remove"):tr("ui.absent")):
                    count<limit?tr("ui.select_species"):tr("ui.max_species");
            if(flag(row,"present")) details=tr("ui.in_pen")+integer(row,"population")+" · "+details;
            if(key!=null && !key.getNamespace().equals("minecraft")) details+=" · "+key.getNamespace();
            entries.add(new Entry(icon,name,details,flag(job,"mayChooseSpecies") && (chosen || count<limit),
                    ()->send(chosen?"workSpeciesRemove":"workSpeciesAdd",string(data,"id"),id)));
        }
        list(entries,targets?tr("ui.species_first"):tr("ui.empty_pen"));
    }
    private void herdTarget() {
        var job=data.getAsJsonObject("work");
        heading=tr("ui.herd");
        subheading=tr("ui.young_hint");
        if(job==null || !job.has("species")) {list(List.of(),tr("ui.no_pen"));return;}
        var row=job.getAsJsonArray("species").asList().stream().map(JsonElement::getAsJsonObject)
                .filter(r->herdSpecies.equals(string(r,"id")) && flag(r,"selected")).findFirst();
        if(row.isEmpty()) {list(List.of(),tr("ui.species_removed"));return;}
        int goal=integer(row.get(),"target");
        var type=BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.tryParse(herdSpecies));
        heading=type.map(t->t.getDescription().getString()).orElse(herdSpecies)+tr("ui.herd_title");
        subheading=tr("ui.in_pen")+integer(row.get(),"population")+tr("ui.with_young")+(goal==0?tr("ui.no_target"):goal);
        if(herdField==null) {
            herdField=new EditBox(font,left+10,listY,panelWidth-20,18,Component.literal(tr("ui.herd_count")));
            herdField.setHint(Component.literal(tr("ui.herd_count")));
            herdField.setMaxLength(10);
            herdField.setFilter(value->value.chars().allMatch(c->c>='0' && c<='9'));
            if(goal>0) herdField.setValue(Integer.toString(goal));
        }
        herdField.setX(left+10);herdField.setY(listY);herdField.setWidth(panelWidth-20);
        addRenderableWidget(herdField);listY+=23;
        var save=small(left+10,listY,Math.min(130,(panelWidth-24)/2),tr("ui.save_target"),()->saveHerdTarget(herdField.getValue()),false);
        boolean editable=flag(job,"mayChooseSpecies") && pendingTicks==0;
        herdField.setResponder(value->save.active=editable && validHerdTarget(value));
        save.active=editable && validHerdTarget(herdField.getValue());
        small(save.getX()+save.getWidth()+4,listY,Math.min(105,(panelWidth-24)/2),tr("ui.clear_target"),()->saveHerdTarget("0"),editable && goal>0);
    }
    private static boolean validHerdTarget(String value) {
        try {return Integer.parseInt(value)>0;} catch(NumberFormatException ex) {return false;}
    }
    private void saveHerdTarget(String value) {
        page=Page.HERD_TARGETS;pageIndex=0;send("workHerdTarget",string(data,"id"),herdSpecies+"="+value);
    }
    private void crops() {
        heading=tr("ui.crop"); subheading=tr("ui.seeds");
        List<Entry> choices=new ArrayList<>();
        var work=data.getAsJsonObject("work");
        if(work==null || !work.has("cropOptions")) {list(choices,tr("ui.no_crops"));return;}
        for(JsonElement option:work.getAsJsonArray("cropOptions")) {
            var row=option.getAsJsonObject();
            String id=string(row,"id"), icon=string(row,"icon");
            boolean fruit=id.equals("pumpkin") || id.equals("melon");
            String detail=fruit?tr("ui.reserve_space"):id.equals("auto")?tr("ui.rotate"):tr("ui.plant");
            if(id.contains(":")) detail=id;
            choices.add(option(icon,cropName(id),detail,()->{
                page=Page.WORK;pageIndex=0;send("workCrop",string(data,"id"),id);
            }));
        }
        list(choices,"");
    }

    private void books() {
        heading = tr("ui.books");
        subheading = join(string(data, "name"), experience(data));
        List<JsonObject> offers = rows("books");
        int maxRank = offers.stream().mapToInt(r -> Math.max(1, integer(r, "rank"))).max().orElse(1);
        if (rankFilter > maxRank) rankFilter = 0;
        int inputWidth = panelWidth - 116;
        if (bookField == null) {
            bookField = new EditBox(font, left + 10, listY, inputWidth, 18, Component.literal(tr("ui.enchant")));
            bookField.setMaxLength(64);
            bookField.setHint(Component.literal(tr("ui.enchant_hint")));
            bookField.setResponder(query -> {
                bookSearch = query;
                pageIndex = 0;
                rebuildWidgets();
                setFocused(bookField);
            });
        } else {
            bookField.setX(left + 10);
            bookField.setY(listY);
            bookField.setWidth(inputWidth);
        }
        addRenderableWidget(bookField);
        addRenderableWidget(Button.builder(Component.literal(rankFilter == 0 ? tr("ui.all_levels") : tr("ui.book_level") + rankFilter),
                ignored -> {
                    rankFilter = (rankFilter + 1) % (maxRank + 1);
                    pageIndex = 0;
                    rebuildWidgets();
                }).bounds(left + panelWidth - 101, listY, 91, 18).build());
        listY += 23;
        List<Entry> entries = new ArrayList<>();
        String query = searchable(bookSearch);
        for (JsonObject row : offers.stream().sorted(VillageLabels.bookOrder()).toList()) {
            int rank = Math.max(1, integer(row, "rank"));
            String enchant = string(row, "enchantment").replace("minecraft:", "").replace('_', ' ');
            if ((rankFilter > 0 && rank != rankFilter) || !(searchable(string(row, "name")) + " " + searchable(enchant)).contains(query)) continue;
            String name = string(row, "name"), price = cost(row);
            entries.add(option("enchanted_book", name, price, () ->
                    confirm(new Decision(Page.BOOKS, name, "enchanted_book", price,
                            tr("ui.book_delivery"), "buy", string(row, "id"), ""))));
        }
        list(entries, offers.isEmpty() ? tr("ui.no_books") : tr("ui.no_book_match"));
    }

    private static String searchable(String text) {
        return java.text.Normalizer.normalize(text.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('ı', 'i').strip();
    }

    private void inventory() {
        heading = data.has("debtGold") ? string(data,"name") + tr("ui.inventory_title") : tr("ui.inventory");
        subheading = string(data, "name") + tr("ui.read_only");
        if (data.has("wealth")) subheading = string(data,"role")+" ("+string(data,"wealth")+tr("ui.read_only_title");
        List<JsonObject> wallet = rows("wallet");
        if (!wallet.isEmpty()) {
            int cardWidth = (panelWidth - 20) / wallet.size();
            for (int i=0; i<wallet.size(); i++) {
                JsonObject row = wallet.get(i);
                String icon = string(row,"icon");
                long reserved = longValue(row,"reserved");
                Entry coin = new Entry(icon, number(longValue(row,"count")) + " " + currencyName(icon),
                        reserved > 0 ? tr("ui.reserved") + number(reserved) : "", false, () -> {});
                RowButton display = new RowButton(left + 10 + i * cardWidth, listY, cardWidth - 1, coin);
                display.active = false;
                display.setTooltip(Tooltip.create(Component.literal(join(coin.title(),coin.detail()))));
                addRenderableWidget(display);
            }
            listY += ROW_HEIGHT + 4;
        }
        int columns = Math.min(9, (panelWidth - 24) / 20);
        int visibleRows = Math.max(1, Math.min(4, (noticeY - listY) / 20));
        int pageSize = columns * visibleRows;
        List<JsonObject> items = rows("inventory");
        int slots = 36;
        for (int i = 0; i < items.size(); i++) {
            slots = Math.max(slots, (items.get(i).has("slot") ? integer(items.get(i), "slot") : i) + 1);
        }
        pageCount = Math.max(1, (slots + pageSize - 1) / pageSize);
        pageIndex = Math.min(pageIndex, pageCount - 1);
        int firstSlot = pageIndex * pageSize;
        int startX = left + (panelWidth - columns * 20) / 2;
        for (int i = 0; i < pageSize && firstSlot + i < slots; i++) {
            JsonObject item = null;
            for (int j = 0; j < items.size(); j++) {
                JsonObject next = items.get(j);
                if ((next.has("slot") ? integer(next, "slot") : j) == firstSlot + i) { item = next; break; }
            }
            addRenderableWidget(new InventorySlot(startX + i % columns * 20,
                    listY + i / columns * 20, item));
        }
    }

    private void treasury() {
        heading = tr("ui.treasury");
        subheading = tr("ui.vault_hint");
        List<Entry> entries = new ArrayList<>();
        for (JsonObject row : rows("coins")) {
            String icon=string(row,"icon");
            entries.add(option(icon, treasuryCoinName(row), tr("ui.vault_count") + number(longValue(row,"count")), () -> {
                selectedCurrency = icon;
                open(Page.WITHDRAW);
            }));
        }
        entries.add(option("hopper", tr("ui.deposit"), tr("ui.deposit_hint"),
                () -> send("treasuryStoreHand","","")));
        entries.add(option("chest", tr("ui.vault_items"), tr("ui.slots", rows("stock").size()), () -> open(Page.STOCK)));
        list(entries,"");
    }

    private void withdraw() {
        JsonObject row=rows("coins").stream().filter(value -> selectedCurrency.equals(string(value,"icon"))).findFirst().orElse(null);
        if (row==null) { heading=tr("ui.withdraw"); subheading=""; list(List.of(),tr("ui.no_currency")); return; }
        long balance=longValue(row,"count");
        heading=treasuryCoinName(row);
        subheading=tr("ui.vault_balance") + number(balance);
        List<Entry> choices=new ArrayList<>();
        for (int amount : new int[]{1,100,1800,27000,Integer.MAX_VALUE}) {
            choices.add(new Entry(selectedCurrency,(amount==Integer.MAX_VALUE?tr("ui.withdraw_all"):(amount==1 ? tr("ui.withdraw_one") : tr("ui.withdraw_amount",number(amount)))),"",
                    flag(data,"canWithdraw") && balance>=(amount==Integer.MAX_VALUE?1:amount),
                    () -> send("treasuryTake",selectedCurrency,Integer.toString(amount))));
        }
        list(choices,"");
    }

    private void stock() {
        heading=tr("ui.vault_items");
        subheading=tr("ui.take_hint");
        List<Entry> choices=new ArrayList<>();
        for (JsonObject row : rows("stock")) {
            String id=Integer.toString(integer(row,"slot"));
            choices.add(new Entry(string(row,"icon"), integer(row,"count")+" × "+string(row,"name"),tr("ui.take"),
                    flag(data,"canWithdraw"),() -> send("treasuryTakeStock",id,"")));
        }
        list(choices,tr("ui.empty_vault"));
    }

    private static String treasuryCoinName(JsonObject coin) {
        String name=string(coin,"name");
        return name.isEmpty() ? currencyName(string(coin,"icon")) : name;
    }
    private static String currencyName(String icon) {
        return switch(icon) {
            case "minecraft:copper_ingot" -> tr("ui.copper");
            case "minecraft:iron_ingot" -> tr("ui.iron");
            case "minecraft:gold_ingot" -> tr("ui.gold");
            case "belediye:madeni_para" -> tr("ui.coins");
            case "minecraft:emerald" -> tr("ui.emerald");
            case "minecraft:diamond" -> tr("ui.diamond");
            default -> icon;
        };
    }
    private static String currency(net.minecraft.world.item.Item item,long amount) {
        if (item==tr.belediye.Belediye.COIN && amount==1) return tr("ui.coin_one");
        return VillageLabels.message(VillageEconomy.currencyLabel(item));
    }
    private static String coins(long amount) {
        return amount==1?tr("ui.one_coin"):number(amount)+tr("ui.coin_suffix");
    }
    private static String number(long value) {
        return java.text.NumberFormat.getIntegerInstance(VillageLabels.locale()).format(value);
    }
    private static long longValue(JsonObject row,String key) {
        return row.has(key) ? row.get(key).getAsLong() : 0;
    }

    private void confirmation() {
        heading = tr("ui.confirm");
        subheading = decision.note();
        if (isCheckout()) {
            orderConfirmation();
            return;
        }
        boolean replacing = decision.action().equals("reassign");
        if (replacing) {
            heading = tr("ui.change");
            confirmationWarning = tr("ui.reset");
            if (flag(chosenResident, "hasOrder")) {
                confirmationWarning += tr("ui.reassign_later");
            }
            warningLines = font.split(Component.literal(confirmationWarning), panelWidth - 35);
            listY += 11 + warningLines.size() * 10;
        }
        var choices=new ArrayList<Entry>();
        choices.add(new Entry(decision.icon(),decision.title(),decision.detail(),false,()->{}));
        choices.add(option(replacing ? "orange_dye" : "lime_dye", tr("ui.confirm"), "", () -> {
                    Page after = decision.parent() == Page.ROLES ? Page.ASSIGN : decision.parent();
                    Decision action = decision;
                    open(after);
                    send(action.action(), action.target(), action.value());
                }));
        list(choices,"");
    }
    private boolean isCheckout() {
        return page == Page.CONFIRM && (selectedOffer != null || decision.action().equals("buy"));
    }

    private VillageCatalog.Offer marketOffer(String id) {
        var base=VillageCatalog.offer(id);
        if(base==null) return null;
        if(data.has("marketUnits")) {
            int unit=integer(data.getAsJsonObject("marketUnits"),id);
            return unit>0 ? base.atUnit(unit) : base;
        }
        return data.has("marketChanges") ? base.atPercent(integer(data.getAsJsonObject("marketChanges"),id)) : base;
    }
    private void confirm(Decision next) {
        var offer=next.action().equals("order")?marketOffer(next.target()):null;
        confirm(next,offer==null?1:offer.quantityStep());
    }

    private void confirm(Decision next,int quantity) {
        decision = next;
        selectedOffer = next.action().equals("order") ? marketOffer(next.target()) : null;
        selectedQuantity = quantity;
        open(Page.CONFIRM);
    }

    private void orderConfirmation() {
        heading = decision.title() + (selectedOffer == null ? tr("ui.buy_title") : tr("ui.order_title"));
        int x = left + 10;
        if (selectedOffer != null) {
            quantityButton(x,listY,selectedOffer,selectedQuantity,n->{ selectedQuantity=n; rebuildWidgets(); },true);
        }
        submitOrder = small(left + panelWidth - 109, footerY, 99,
                selectedOffer == null ? tr("ui.buy_book") : tr("ui.confirm_order"), this::placeOrder, false);
        refreshOrderQuote();
    }

    private void quantityButton(int x,int y,VillageCatalog.Offer offer,int current,
                                java.util.function.IntConsumer select,boolean enabled) {
        var button=small(x,y,72,tr("ui.count")+current+" ▾",
                ()->minecraft.setScreen(new OrderQuantityScreen(this,offer,current,x,y,select)),enabled);
        button.setTooltip(Tooltip.create(Component.literal(tr("ui.show_quantities"))));
    }

    private void refreshOrderQuote() {
        int quantity = selectedOffer==null?1:selectedQuantity;
        boolean book = selectedOffer == null;
        if (book) {
            orderQuote = rows("books").stream().filter(row -> decision.target().equals(string(row, "id")))
                    .map(row -> new VillageCatalog.Quote(1, tr.belediye.Belediye.COIN, integer(row, "price"),
                            integer(row, "price"))).findFirst().orElse(null);
        } else {
            boolean valid = quantity >= 1 && quantity <= selectedOffer.count() && quantity % selectedOffer.quantityStep() == 0;
            orderQuote = valid ? selectedOffer.quote(quantity) : null;
        }
        copperDue = orderQuote == null ? 0 : orderQuote.copper();
        String preview = book ? tr("ui.book_unavailable") : tr("ui.invalid_quantity");
        boolean payable = false;
        if (orderQuote != null && !book && !currentMerchant()) {
            preview = tr("ui.changed");
        } else if (orderQuote != null && minecraft.player != null) {
            var payment = MarketPayment.checkoutPreview(minecraft.player, orderQuote.currency(), orderQuote.price(), "",
                    book ? new ItemStack(Items.ENCHANTED_BOOK) : ItemStack.EMPTY,book?null:selectedOffer.item());
            payable = payment.payable();
            preview = VillageLabels.message(payment.description());
            if(book && !payable && MarketPayment.available(minecraft.player,orderQuote.currency())<copperDue) {
                String option=rows("books").stream().filter(row->decision.target().equals(string(row,"id")))
                        .map(row->string(row,"alternative")).findFirst().orElse("");
                if(!option.isEmpty()) preview=tr("ui.alternative")+option;
            }
            if(!book && payable && VillageEconomy.isMoneyExchange(selectedOffer.item())) preview+=tr("ui.exchange");
        }
        if (selectedOffer != null) {
            String product = VillageLabels.message(MerchantParcel.description(selectedOffer.item()));
            if (!product.isEmpty()) preview += "\n" + product;
        }
        paymentLines = font.split(Component.literal(preview), panelWidth - 24);
        checkoutSummary = tr("ui.quantity_summary", decision.title(), quantity, orderQuote == null ? "" : tr("ui.total_summary",number(copperDue)), preview);
        submitOrder.active = payable && pendingTicks == 0;
        submitOrder.setTooltip(Tooltip.create(Component.literal(preview)));
    }

    private boolean currentMerchant() {
        return flag(data, "orderReady") && decision.value().equals(string(data, "merchantQuote"));
    }


    private void placeOrder() {
        refreshOrderQuote();
        if (!submitOrder.active || orderQuote == null) return;
        String value = "";
        if (selectedOffer != null) value = decision.value() + "|" + value + "|" + orderQuote.quantity();
        open(decision.parent());
        send(decision.action(), decision.target(), value);
    }

    private void renderOrder(GuiGraphics g) {
        int x = left + 12;
        if(selectedOffer==null) g.drawString(font,tr("ui.single"),x,listY+5,INK,false);
        if (selectedOffer != null && selectedOffer.quantityStep() > 1)
            g.drawString(font, selectedOffer.quantityStep() + tr("ui.multiples"), x+76, listY + 5, MUTED, false);
        String total = orderQuote == null ? "—" : number(orderQuote.price()) + " " + currency(orderQuote.currency(),orderQuote.price());
        String delivery = selectedOffer == null ? tr("ui.immediate") : duration(selectedOffer.deliveryTicks(integer(data, "merchantLevel")) / 20);
        g.drawString(font, fit(font, tr("ui.total") + total + tr("ui.delivery") + delivery, panelWidth - 24), x, listY + 23, INK, false);
        int y=listY+50;
        for (var line : paymentLines) {
            if (y + font.lineHeight > footerY - 2) break;
            g.drawString(font, line, x, y, GREEN, false);
            y += font.lineHeight + 1;
        }
    }

    @Override public Component getNarrationMessage() {
        if (isCheckout()) return Component.literal(checkoutSummary);
        if ((page == Page.INVENTORY || page == Page.TAXES) && subheading != null)
            return Component.literal(heading + ". " + subheading);
        if (confirmationWarning != null && !confirmationWarning.isEmpty()) {
            return Component.literal(decision.note() + ". " + decision.title() + ". " + decision.detail() + ". " + confirmationWarning);
        }
        return super.getNarrationMessage();
    }

    private void list(List<Entry> entries, String empty) {
        int perPage = Math.max(1, (noticeY - listY) / ROW_HEIGHT);
        pageCount = Math.max(1, (entries.size() + perPage - 1) / perPage);
        pageIndex = Math.min(pageIndex, pageCount - 1);
        if (entries.isEmpty()) emptyText = empty;
        int first = pageIndex * perPage;
        for (int i = first; i < Math.min(first + perPage, entries.size()); i++) {
            Entry entry = entries.get(i);
            int y=listY + (i - first) * ROW_HEIGHT;
            RowButton button = new RowButton(left + 10,y,panelWidth - 20 - (entry.order()==null?0:76),entry);
            button.active = entry.enabled() && pendingTicks == 0;
            addRenderableWidget(button);
            if(entry.order()!=null) {
                var offer=VillageCatalog.offer(entry.order().target());
                quantityButton(left+panelWidth-82,y+2,offer,offer.quantityStep(),
                        n->confirm(entry.order(),n),button.active);
            }
        }
    }

    private static Entry option(String icon, String label, String detail, Runnable choose) {
        return new Entry(icon, label, detail, true, choose);
    }

    private void footer() {
        boolean root = page == Page.HOME || page == Page.RESIDENT || page == Page.TREASURY;
        boolean cancel = page == Page.CONFIRM && decision.action().equals("reassign");
        small(left + 10, cancel ? 60 : 48, root ? tr("ui.close") : cancel ? tr("ui.cancel") : tr("ui.back"),
                root ? this::onClose : this::back, true);
        int right = left + panelWidth - 10;
        if (pageCount > 1) {
            small(right - 23, 23, "›", () -> turn(1), pageIndex + 1 < pageCount);
            small(right - 82, 23, "‹", () -> turn(-1), pageIndex > 0);
            right -= 87;
        }
        if (page == Page.DISCOVERIES) {
            Button discover = small(right - 80, 80, tr("ui.record"), () -> send("discover", "", ""), pendingTicks == 0);
            discover.setTooltip(Tooltip.create(Component.literal(tr("ui.record_hint"))));
            small(right - 131, 47, tr("ui.refresh"), () -> send("refresh", "", ""), pendingTicks == 0);
        } else if (page == Page.WORK_OVERVIEW) {
            small(right - 48, 48, tr("ui.refresh"), () -> requestOverview(pageIndex), pendingTicks == 0);
        } else if (page != Page.CONFIRM) {
            small(right - 48, 48, tr("ui.refresh"), () -> send(page == Page.TAXES ? "taxes" : "refresh", "", ""), pendingTicks == 0);
        }
    }

    private Button small(int x, int w, String caption, Runnable press, boolean enabled) {
        return small(x,footerY,w,caption,press,enabled);
    }
    private Button small(int x,int y,int w,String caption,Runnable press,boolean enabled) {
        Button result = Button.builder(Component.literal(caption), ignored -> press.run()).bounds(x, y, w, 18).build();
        result.active = enabled;
        return addRenderableWidget(result);
    }

    private void send(String action, String target, String value) {
        if (pendingTicks > 0) return;
        pendingTicks = 100;
        BelediyeClient.send(action, target, value);
        rebuildWidgets();
    }

    private void open(Page next) {
        if (next != Page.CONFIRM) selectedOffer = null;
        if(next==Page.SPECIES || next==Page.HERD_TARGETS) herdRefreshTicks=0;
        if(next==Page.HOME || next==Page.RESIDENT) catalogField=null;
        if(next==Page.MINE_PRODUCTS) mineProductField=null;
        page = next;
        pageIndex = 0;
        rebuildWidgets();
    }

    private void back() {
        open(switch (page) {
            case CONFIRM -> decision.parent();
            case ROLES -> Page.ASSIGN;
            case CROPS, SPECIES, HERD_TARGETS, MINE_PRODUCTS -> Page.WORK;
            case HERD_TARGET -> Page.HERD_TARGETS;
            case ORDERS, INVENTORY, BOOKS, WORK, EQUIPMENT, QUICK_SELL -> Page.RESIDENT;
            case SALE_AMOUNT -> Page.QUICK_SELL;
            case WITHDRAW, STOCK -> Page.TREASURY;
            default -> Page.HOME;
        });
    }

    private void turn(int delta) {
        int next = Math.max(0, Math.min(pageCount - 1, pageIndex + delta));
        if (page == Page.WORK_OVERVIEW) {
            if (next != pageIndex) requestOverview(next);
            return;
        }
        if (pageIndex != next) { pageIndex = next; rebuildWidgets(); }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        if (pageCount > 1 && delta != 0 && x >= left && x <= left + panelWidth && y >= listY && y < footerY) {
            turn(delta > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(x, y, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && page != Page.HOME && page != Page.RESIDENT && page != Page.TREASURY) {
            back();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        renderBackground(g);
        int right = left + panelWidth;
        g.fill(left + 3, top + 4, right + 3, top + panelHeight + 4, 0x66000000);
        g.fill(left, top, right, top + panelHeight, PAPER);
        g.renderOutline(left, top, panelWidth, panelHeight, BORDER);
        g.fill(left + 1, top + 1, right - 1, top + 24, GREEN);
        g.fill(left + 1, top + 24, right - 1, top + 26, GOLD);
        g.drawString(font, fit(font, heading, panelWidth - 24), left + 11, top + 8, 0xffffefd0, false);
        g.drawString(font, fit(font, subheading, panelWidth - 24), left + 11, top + 32, MUTED, false);
        if (isCheckout()) renderOrder(g);
        if (!warningLines.isEmpty()) {
            int y = top + 46;
            g.fill(left + 10, y, right - 10, listY - 4, 0xffedcf9f);
            g.fill(left + 10, y, left + 13, listY - 4, 0xff985b28);
            for (int i = 0; i < warningLines.size(); i++)
                g.drawString(font, warningLines.get(i), left + 17, y + 4 + i * 10, 0xff543419, false);
        }
        if (!emptyText.isEmpty()) g.drawString(font, emptyText, left + 12, listY + 5, INK, false);
        for (int i = 0; i < Math.min(3, messageLines.size()); i++)
            g.drawString(font, messageLines.get(i), left + 12, noticeY + 2 + i * 10, GREEN, false);
        if (pageCount > 1) {
            String counter = (pageIndex + 1) + "/" + pageCount;
            g.drawString(font, counter, right - 51 - font.width(counter) / 2, footerY + 5, INK, false);
        }
        super.render(g, mouseX, mouseY, delta);
    }

    private static String join(String a, String b) { return b.isEmpty() ? a : a.isEmpty() ? b : a + " · " + b; }
    private static String string(JsonObject row, String key) {
        return VillageLabels.field(row,key);
    }
    private static int integer(JsonObject row, String key) { return row.has(key) ? row.get(key).getAsInt() : 0; }
    private static boolean flag(JsonObject row, String key) { return row.has(key) && row.get(key).getAsBoolean(); }
    private List<JsonObject> rows(String key) {
        List<JsonObject> list = new ArrayList<>();
        JsonArray values = data.getAsJsonArray(key);
        if (values != null) for (JsonElement element : values) list.add(element.getAsJsonObject());
        return list;
    }
    private static String duration(int seconds) {
        if (seconds<60) return seconds+tr("ui.sec");
        return seconds/60+tr("ui.min")+(seconds%60==0?"":" "+seconds%60+tr("ui.sec"));
    }
    private static String cost(JsonObject row) {
        String unit = currencyName(string(row,"currency"));
        return number(integer(row, "price")) + " " + unit;
    }
    private static ItemStack stack(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.get(key).getDefaultInstance().copy();
    }
    private static String fit(Font font, String label, int width) {
        if (font.width(label) <= width) return label;
        return font.plainSubstrByWidth(label, Math.max(1, width - font.width("…"))) + "…";
    }

    private static final class RowButton extends Button {
        private final Entry entry;
        private final ItemStack picture;
        RowButton(int x, int y, int width, Entry entry) {
            super(x, y, width, ROW_HEIGHT - 2, Component.literal(join(entry.title(), entry.detail())),
                    ignored -> entry.choose().run(), DEFAULT_NARRATION);
            this.entry = entry;
            picture = stack(entry.icon());
            setTooltip(Tooltip.create(getMessage()));
            setTooltipDelay(650);
        }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean selected = active && isHoveredOrFocused();
            g.fill(x, y, x + w, y + h, selected ? 0xffd3dfc8 : active ? 0xfff7eedb : 0xffe1d7c1);
            g.renderOutline(x, y, w, h, selected ? GREEN : 0xffbba788);
            g.renderFakeItem(picture, x + 4, y + 3);
            Font f = Minecraft.getInstance().font;
            if (entry.detail().isEmpty()) {
                g.drawString(f, fit(f, entry.title(), w - 30), x + 25, y + 7, INK, false);
            } else {
                g.drawString(f, fit(f, entry.title(), w - 30), x + 25, y + 2, INK, false);
                g.drawString(f, fit(f, entry.detail(), w - 30), x + 25, y + 12, MUTED, false);
            }
        }
    }

    private static final class TaxRow extends StringWidget {
        static final int HEIGHT = 18;
        private final String[] cells;
        private final int nameWidth, currencyWidth;
        private final boolean header, striped;

        TaxRow(int x, int y, int width, Font font, String[] cells, Component summary,
               boolean header, boolean striped) {
            super(x, y, width, HEIGHT, summary, font);
            this.header = header;
            this.striped = striped;
            active = !header;
            currencyWidth = width / 2;
            nameWidth = width - (cells.length-1)*currencyWidth;
            this.cells = new String[cells.length];
            boolean clipped = false;
            for (int column = 0; column < cells.length; column++) {
                int available = column == 0 ? nameWidth : currencyWidth;
                this.cells[column] = fit(font, cells[column], available - 8);
                if (!this.cells[column].equals(cells[column])) clipped = true;
            }
            if (clipped) {
                setTooltip(Tooltip.create(summary));
                setTooltipDelay(500);
            }
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput narration) {
            narration.add(NarratedElementType.TITLE, getMessage());
        }

        @Override public boolean mouseClicked(double x, double y, int button) { return false; }

        @Override public void renderWidget(GuiGraphics g, int mx, int my, float delta) {
            int x = getX(), y = getY(), w = getWidth();
            int nameEnd = x + nameWidth;
            g.fill(x, y, x + w, y + HEIGHT, header ? GREEN : striped ? 0xffe5d9bf : 0xfff7eedb);
            if (isFocused()) g.renderOutline(x, y, w, HEIGHT, GREEN);
            int ink = header ? 0xffffefd0 : INK;
            g.drawString(getFont(), cells[0], x + 4, y + 5, ink, false);
            for (int column = 1; column < cells.length; column++) {
                int right = nameEnd + column * currencyWidth;
                String value = cells[column];
                g.drawString(getFont(), value, right - 4 - getFont().width(value), y + 5, ink, false);
            }
        }
    }

    private static final class InventorySlot extends Button {
        private final ItemStack item;
        private final int count;
        InventorySlot(int x, int y, JsonObject row) {
            super(x, y, 19, 19, Component.literal(row == null ? tr("ui.empty") : string(row, "name")),
                    ignored -> {}, DEFAULT_NARRATION);
            active = false;
            item = row == null ? ItemStack.EMPTY : stack(string(row, "icon"));
            count = row == null ? 0 : integer(row, "count");
            if (!item.isEmpty()) setTooltip(Tooltip.create(Component.literal(getMessage().getString() + " × " + count)));
        }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
            int x = getX(), y = getY();
            g.fill(x, y, x + 19, y + 19, 0xffd4c6a9);
            g.renderOutline(x, y, 19, 19, BORDER);
            if (!item.isEmpty()) {
                g.renderFakeItem(item, x + 1, y + 1);
                g.renderItemDecorations(Minecraft.getInstance().font, item, x + 1, y + 1,
                        count > 1 ? Integer.toString(count) : null);
            }
        }
    }
}
