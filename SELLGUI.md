# Sell menu recovery and profiling

## What survives a restart

The sell menu stores the basket in the player's persistent data container, alongside the inventory. Moving items in the menu updates that data in memory. Immediately before a sale enters the payment step, the plugin marks the payment as pending and calls `Player.saveData()`. This adds synchronous save work when confirming a sale.

Closing the menu or cancelling a sale before payment returns the original stacks. The plugin also checks for an unfinished basket on join and before opening the menu. If storage is full, it keeps only the overflow for the next recovery attempt. Free some space and reopen the sell menu to retry.

## Interrupted payments and refunds

Player saves, shop storage and external economy transactions are independent. If the last player save shows an interrupted payment or refund, the plugin leaves the decision to an administrator. On join or the next menu open it writes a report under `sell-recovery/` in the plugin data folder.

1. Match the player's UUID and the operation ID in the log to the report. The `.txt.info` file records the UTC timestamp and, for payment attempts, the products, units and expected prices.
2. Compare the report with the economy ledger, shop stock and player inventory. The report can still show a pending payment after a successful sale if the server crashed before the next player save.
3. Reconcile only missing items or funds. The `.txt` file contains one Base64-encoded Bukkit `ItemStack.serializeAsBytes()` result per line. It may include the entire original basket even if only part of it was sold. Record the operation ID when resolving the case to avoid processing it twice.

Recovery depends on working player data persistence. If player inventories are synchronized across servers, verify that the same system synchronizes the player's persistent data with the inventory.

## Measuring menu work

Start the JVM with `-Dexcellentshop.profileSellGui=true` before `-jar`. When the menu closes, the plugin logs the slot count and aggregate times for product lookup, prices and lore processing in microseconds. The full-window time includes the previews rendered inside those packets, so do not sum it with the other counters. These measurements exclude network latency and payment save time.

## Integration checks

Use an isolated server with the production economy, packet and inventory plugins. Check partial sales, full inventories, metadata variants, rapid shift-clicks, event cancellation, closing during checkout and reconnects. Compare the quantities in storage, on the cursor and in the basket with shop stock and account balances. Test recovery from a forced restart only on an isolated copy.
