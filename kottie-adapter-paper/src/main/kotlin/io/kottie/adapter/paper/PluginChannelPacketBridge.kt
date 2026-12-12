package io.kottie.adapter.paper

/**
 * Re-export of shared plugin-channel bridge (lives in kottie-packets since 2.8.2).
 * Nested types: use [io.kottie.packets.PluginChannelPacketBridge.OutboundSink] directly —
 * Kotlin typealiases do not re-export nested classes.
 */
typealias PluginChannelPacketBridge = io.kottie.packets.PluginChannelPacketBridge
typealias PluginMessagePayload = io.kottie.packets.PluginMessagePayload
typealias PluginChannelOutboundSink = io.kottie.packets.PluginChannelPacketBridge.OutboundSink
