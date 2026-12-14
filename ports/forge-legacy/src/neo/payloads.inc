    public static void register() {
        net.neoforged.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (net.neoforged.neoforge.network.event.RegisterPayloadHandlerEvent event) -> {
            var registrar = event.registrar("belediye").versioned(PROTOCOL);
            registrar.play(Request.ID, in -> new Request(Frame.read(in, REQUESTS)), builder -> {
                builder.server((packet, context) -> context.workHandler().execute(() -> {
                    if (!(context.player().orElse(null) instanceof ServerPlayer player)
                            || player.connection == null || !player.connection.isAcceptingMessages()) return;
                    ServerReceiver receiver = SERVER.get(packet.frame.id);
                    if (receiver != null) packet.frame.deliver(input -> receiver.receive(
                            player.serverLevel().getServer(), player, player.connection, input,
                            (id, reply) -> ServerPlayNetworking.send(player, id, reply)));
                }));
            });
            registrar.play(Update.ID, in -> new Update(Frame.read(in, UPDATES)), builder -> {
                builder.client((packet, context) -> context.workHandler().execute(() -> {
                    var connection = context.channelHandlerContext().pipeline().get(Connection.class);
                    var receiver = CLIENT.get(packet.frame.id);
                    if (connection != null && receiver != null)
                        packet.frame.deliver(input -> receiver.accept(connection, input));
                }));
            });
        });
    }

    private record Request(Frame frame) implements CustomPacketPayload {
        static final ResourceLocation ID = ForgeNetwork.id("request");
        @Override public ResourceLocation id() { return ID; }
        @Override public void write(FriendlyByteBuf out) { frame.write(out); }
    }

    private record Update(Frame frame) implements CustomPacketPayload {
        static final ResourceLocation ID = ForgeNetwork.id("update");
        @Override public ResourceLocation id() { return ID; }
        @Override public void write(FriendlyByteBuf out) { frame.write(out); }
    }
