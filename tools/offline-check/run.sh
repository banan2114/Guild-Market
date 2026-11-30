#!/bin/bash
LIBS=/tmp/libs
JAVA=/tmp/jdk21/jdk4py/java-runtime/bin/java
CFG=/tmp/gm-config-run
rm -rf "$CFG"; mkdir -p "$CFG"
P=ru.arena.guildmarket.economy
$JAVA -Dguildmarket.testConfigDir="$CFG" -cp $LIBS/harness.jar:$LIBS/mod-tests.jar:$LIBS/mod-main.jar:$LIBS/gson.jar:$LIBS/jdk21-extra.jar runner.TestRunner \
 $P.CatalogAndPurchaseTest $P.ContractsTest $P.FavoritesTest $P.HistoryAndSalesTest $P.InventoryOpsTest \
 $P.MailRelistTest $P.MailboxTransfersTest $P.MarketEngineTest $P.MarketStoreTest $P.MarketUiModelTest \
 $P.ReliabilityTest $P.ReturnsAndDiagnosticsTest $P.StorageReliabilityTest $P.TradeMathTest $P.UiRequestsTest $P.WarehousesTest $P.LongEventsTest $P.ElasticityTest $P.BankTest $P.ReputationTest $P.MarketViewJsonTest $P.AnalyticsTest $P.OptMarketTest $P.DeedsTest
