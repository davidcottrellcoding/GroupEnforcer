package com.groupenforcer;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

/**
 * Dev entrypoint: launches a RuneLite client with this plugin loaded. Run this from your IDE, or with
 * {@code ./gradlew run} if you add an application plugin block.
 */
public class GroupEnforcerPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(GroupEnforcerPlugin.class);
		RuneLite.main(args);
	}
}
