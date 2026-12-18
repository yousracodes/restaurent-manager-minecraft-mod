# Custom Currency Setup

By default, customers pay in **vanilla emeralds**. You can switch to any modded item currency (Create: Numismatics, Lightman's Currency, Create: Deco, etc.) in the config file , no extra mod dependency required.

## Steps

1. Launch the game once to generate `config/restaurantmanager-common.toml`.
2. Open `config/restaurantmanager-common.toml` and edit the `[currency]` section:
   - `enableCustomCurrency = true` , turns on custom currency (`false` = vanilla emeralds).
   - `currencyName` — label shown in orders and stats (e.g. `"spurs"`, `"coins"`).
   - `unitsPerEmerald` — how many base currency units equal `1` emerald reward.
   - `denominations` — list of `"modid:item_id=value"` items. Payouts automatically use the largest coins first.
3. Save and restart Minecraft.

> **Tip:** Press `F3 + H` in-game to see the exact `modid:item_id` of any item.  
> **Fallback:** If a configured item is missing or uninstalled, it is skipped; if none exist, payouts safely fall back to vanilla emeralds.

---

## Examples

### Create: Numismatics (`1 emerald = 64 spurs = 1 cog`)
```toml
[currency]
	enableCustomCurrency = true
	currencyName = "spurs"
	unitsPerEmerald = 64.0
	denominations = [
		"numismatics:sun=4096",
		"numismatics:crown=512",
		"numismatics:cog=64",
		"numismatics:sprocket=16",
		"numismatics:bevel=8",
		"numismatics:spur=1"
	]
```

### Lightman's Currency (`1 emerald = 100 copper = 1 gold`)
```toml
[currency]
	enableCustomCurrency = true
	currencyName = "coins"
	unitsPerEmerald = 100.0
	denominations = [
		"lightmanscurrency:coin_netherite=100000",
		"lightmanscurrency:coin_diamond=10000",
		"lightmanscurrency:coin_emerald=1000",
		"lightmanscurrency:coin_gold=100",
		"lightmanscurrency:coin_iron=10",
		"lightmanscurrency:coin_copper=1"
	]
```

### Single-Coin Mod (`1 emerald = 5 coins`)
```toml
[currency]
	enableCustomCurrency = true
	currencyName = "gold coins"
	unitsPerEmerald = 5.0
	denominations = ["createdeco:gold_coin=1"]
```
