# Manual Restaurant Registration

## Feature objective

Manual Restaurant Registration is an alternative to enclosed-room detection. It will allow players to operate outdoor restaurants, open-air cafes, food stalls, market counters, temporary setups, and mixed indoor/outdoor restaurants.

Automatic room detection remains available. Existing enclosed restaurants keep their current zero-setup workflow, while manual restaurants use explicit restaurant ownership for service blocks and seating.

## Delivery status

| Phase | Scope | Status |
|---|---|---|
| 1 | Persistence foundation, migration, service ownership, integration tests | Implemented; automated validation passed |
| 2 | Manual restaurant creation and Cash Register/Door Bell registration workflow | Implemented; automated validation passed |
| 3 | Restaurant-aware Chair/Table Link Tool | Implemented; automated validation passed |
| 4 | Customer spawning, routing, capability selection, and lifecycle handling | Implemented; automated validation passed |
| 5 | Management UI, setup diagnostics, highlights, and messages | Implemented; automated validation passed |
| 6 | Full migration, multiplayer, regression, and performance validation | Implemented; automated validation passed |
| 7 | Customer restricted areas | Implemented; automated validation passed |

All Phases (1–7) of Manual Restaurant Registration are now implemented and validated. Capability-aware spawning, restaurant-UUID target ownership, setup diagnostics, mode switching, binding management, registered-block highlighting, sign-removal configuration preservation, out-of-range warnings, and customer restricted areas are active.

### Phase 1 validation record

Validated on December 3, 2026:

```powershell
.\gradlew.bat check compileGameTestJava
```

Result:

- Build successful.
- Main source compiled.
- GameTest source set compiled.
- Seven existing customer waypoint regression checks passed.
- Four direct Phase 1 integration checks passed.
- The direct harness is now part of `gradle check` through `checkManualRegistrationPhaseOne`.

The dedicated Forge GameTest server was also attempted. Forge reached runtime asset preparation, but Mojang language-asset requests repeatedly timed out before the server launched. This was an environment/download failure, not a test failure. The GameTest cases remain compiled and can be run after the local Minecraft asset cache is complete.

## Core design rules

1. Room detection may discover a restaurant, but restaurant UUID ownership determines which service points customers can use.
2. A service block or marker can belong to only one restaurant.
3. A restaurant may own multiple Cash Registers and Door Bells.
4. Existing saves must load without requiring players to rebuild restaurants.
5. Automatic room behavior remains available for old and new enclosed restaurants.
6. The Chair/Table Link Tool remains dedicated to seating.
7. Restricted areas use a separate tool and do not affect players or unrelated mobs.
8. All ownership and distance checks are performed by the server. Item NBT is never treated as authorization.

## Phase 1: persistence and ownership foundation

### Implemented data model

Restaurants now have a layout mode:

- `ROOM`: the existing enclosed-room workflow.
- `MANUAL`: explicit service and seating registration without requiring an enclosed room.

Restaurants now persist a collection of service bindings. Each binding contains:

- Service role: `DOOR_BELL` or `CASH_REGISTER`.
- Block position.
- Primary status.

Multiple service blocks of the same role are supported by the save model. One binding per role is normalized as primary. Removing a primary binding automatically promotes another binding of the same role.

The old `doorBellPos` and `counterPos` fields are still written for transitional compatibility. Existing code can continue using `getDoorBellPos()` and `getCounterPos()` while later phases adopt the full binding collections.

### Ownership index

`RestaurantManager` rebuilds an in-memory service-block ownership index when restaurant data loads:

```text
Block position -> Restaurant UUID
```

This provides constant-time ownership lookup and prevents two restaurants from registering the same physical service block.

Explicit binding rules implemented in Phase 1:

- The restaurant UUID, service role, and position must be present.
- The target restaurant must exist.
- An unowned position can be registered.
- A position already owned by the same restaurant can be updated.
- A position owned by another restaurant cannot be stolen.
- Unregistering a service block removes its ownership-index entry.
- Removing a restaurant removes all of its index entries.

Player ownership, dimension, distance, block-type, and active-sign validation will be added at the interaction boundary in Phase 2.

### Marker ownership

Seating and layout markers can now persist an optional Restaurant UUID.

The marker save format remains backward compatible:

- Old markers without a UUID load as unowned.
- New owned markers retain their UUID after save/load.
- Re-marking a position without specifying a UUID preserves its existing owner.
- New API overloads allow seats, tables, counters, and doorbells to be marked with a Restaurant UUID.

The existing Chair/Table Link Tool records ownership when it creates new room-based links. Explicit sign selection for manual restaurants is Phase 3.

### Save version and migration

Restaurant saved data now writes:

```text
dataVersion = 1
```

Migration behavior for pre-versioned worlds:

- Missing layout mode becomes `ROOM`.
- Existing `doorBellPos` becomes a primary `DOOR_BELL` binding.
- Existing `counterPos` becomes a primary `CASH_REGISTER` binding.
- Restaurant ID, bounds, owner, menus, statistics, open state, and active state remain unchanged.
- The ownership index is rebuilt from migrated bindings.
- Old marker data remains readable.

The migration is read-compatible and does not delete legacy fields. A world backup is still recommended before using a new mod build.

### Phase 1 integration coverage

The GameTest suite covers:

1. A `MANUAL` restaurant with one Door Bell and two Cash Registers survives save/load.
2. Primary service selection survives save/load.
3. The service ownership index is rebuilt after loading.
4. Pre-versioned `doorBellPos` and `counterPos` fields migrate into bindings.
5. A pre-versioned restaurant defaults to `ROOM` mode.
6. One service block cannot be claimed by two restaurants.
7. Marker Restaurant UUID ownership survives save/load.

Test sources:

- `src/gameTest/java/com/restaurantmanager/restaurant/ManualRegistrationPhaseOneGameTests.java`
- `src/gameTest/java/com/restaurantmanager/seating/SeatingOutlineGameTests.java`

## Phase 2: manual restaurant and service-block workflow

### Phase 2 validation record

Validated on December 3, 2026:

```powershell
.\gradlew.bat check compileGameTestJava
```

Result:

- Build successful.
- Main, direct-test, and GameTest source sets compiled.
- Seven existing customer waypoint regression checks passed.
- Four Phase 1 integration checks passed.
- Two Phase 2 integration checks passed.
- The Phase 2 harness is part of `gradle check` through `checkManualRegistrationPhaseTwo`.

Phase 2 integration coverage verifies that a manual draft is active, closed, owned, anchored, and in `MANUAL` mode. It also verifies selection NBT for restaurant UUID, dimension and sign position, plus selection clearing.

### Restaurant creation

When a Restaurant Sign is placed:

```text
Place Restaurant Sign
        |
        +-- Enclosed room found -> create ROOM restaurant
        |
        +-- No room found ------> create closed MANUAL restaurant draft
```

A manual draft:

- Receive a Restaurant UUID immediately.
- Be owned by the sign placer.
- Start closed.
- Preserve normal restaurant menus and progression.
- Display setup instructions instead of room-detection debug spam.

An existing unregistered Restaurant Sign from an older save can lazily create a manual draft when its owner first selects it with a service item.

### Selecting a restaurant with a service item

1. Hold a Cash Register or Door Bell.
2. Right-click a registered Restaurant Sign.
3. The held stack stores the selected Restaurant UUID and dimension.
4. Its tooltip shows the selected restaurant name and sign position.
5. The selection remains available for batch placement.
6. Sneak-right-click the selected sign to clear the selection.

### Registering service blocks

After selecting a restaurant:

- Place a matching service block to register the new block.
- Or right-click an already placed matching block to register it.
- Sneak-right-click a registered block with the matching item to unregister it.
- Breaking the block unregisters it automatically.
- Selecting a different restaurant and clicking an existing block requests reassignment.

Server validation requires:

- Active restaurant and matching sign UUID.
- Restaurant ownership.
- Same dimension.
- Matching service item and block type.
- Loaded target chunk.
- A maximum binding distance of 64 blocks.
- No ownership conflict with another restaurant.

The item selection is only a hint. The server independently resolves the restaurant and authorizes every mutation.

Registered service blocks are protected from being broken by another player. Unbound service blocks near a `ROOM` restaurant retain automatic assignment; unbound blocks never auto-register to a `MANUAL` restaurant.

## Phase 3: Chair/Table Link Tool integration

The tool remains seating-only.

Manual workflow:

1. Right-click the Restaurant Sign with the Chair/Table Link Tool.
2. The tool stores the selected Restaurant UUID.
3. Click a chair.
4. Click its table.
5. Both markers and the link are owned by the selected restaurant.

Compatibility workflow:

- An unselected tool used inside an existing detected room continues to infer the restaurant automatically.
- Explicit selection takes precedence over room proximity.
- A chair and table must belong to the same restaurant.
- A table may be shared by multiple chairs in that restaurant.
- Removing an endpoint cleans the connected chair/table group as it does today.

The tool will never register Cash Registers, Door Bells, or restricted areas.

The selected restaurant remains on the tool after a link is completed so several chairs can be registered in one setup session. Sneak-right-clicking the selected sign clears the selection. The tooltip and enchantment-style glint show when an explicit restaurant is selected.

Server validation requires:

- An active restaurant and matching Restaurant Sign UUID.
- Restaurant ownership.
- The selected restaurant and clicked endpoints to be in the same dimension.
- Loaded endpoint chunks.
- Both endpoints to be within 64 blocks of the Restaurant Sign for explicit/manual selection.
- No seating-marker or link ownership conflict with another restaurant.

Chair selection is kept as pending item state. Markers and the persistent link are committed together only after a valid table is clicked, so a failed table selection does not erase or leave behind a chair marker. Sneak-click removal is owner-authorized and clears the complete connected group, including every chair sharing the table.

### Phase 3 validation record

Validated on December 4, 2026:

```powershell
.\gradlew.bat check compileGameTestJava
```

Result:

- Build successful.
- Main, direct-test, and GameTest source sets compiled.
- Seven existing customer waypoint regression checks passed.
- Four Phase 1 and two Phase 2 integration checks remained green.
- Three Phase 3 integration checks passed through `checkManualRegistrationPhaseThree`.
- Phase 3 checks cover tool selection NBT, explicit manual links, shared tables, cross-restaurant endpoint exclusion, marker ownership, persistence, and group cleanup.

The dedicated Forge GameTest server was attempted. Forge reached runtime asset preparation, but Mojang language-asset downloads repeatedly timed out before server launch. The new `manualRestaurantOwnsSharedTableLinks` GameTest compiled successfully and can run once the local asset cache is complete.

## Phase 4: customer integration

### Restaurant capability selection

A restaurant advertises only the customer types its currently loaded, valid setup can serve.

Dine-in capability requires:

- An arrival point, normally a Door Bell.
- At least one valid chair/table link.
- Walkable interaction positions.

Takeout capability requires:

- At least one valid Cash Register.
- A Door Bell is preferred but optional for a food stall.
- Without a Door Bell, the primary register or sign becomes the arrival anchor.

Customer spawning uses only available capabilities:

- Dine-in only setup -> dine-in customers only.
- Takeout only setup -> takeout customers only.
- Both capabilities -> existing mixed customer selection.
- No capability -> the manual restaurant cannot open.

### Customer targets

Customers query targets by their assigned Restaurant UUID, not by proximity to room bounds.

They use:

- The restaurant's primary Door Bell for arrival and exit.
- An available registered Cash Register for takeout.
- A chair/table link owned by the restaurant for dine-in.
- Queue points owned by the restaurant.

If a service block or seating link disappears during a visit, the customer releases its reservation and tries another valid target owned by the same restaurant. If no replacement exists, it leaves gracefully without receiving targets from a neighboring restaurant.

Closing or detaching a manual restaurant finds customers globally by Restaurant UUID rather than by a room-bounds entity query. Owned queue markers are filtered by UUID; legacy unowned queue markers remain available only to `ROOM` restaurants.

### Phase 4 validation record

Validated on December 8, 2026:

```powershell
.\gradlew.bat check compileGameTestJava
.\gradlew.bat runGameTestServer
```

Result:

- Build successful.
- Five direct Phase 4 integration checks passed through `checkManualRegistrationPhaseFour`.
- All 22 required Forge GameTests passed, including four dedicated Phase 4 runtime cases.
- Runtime coverage verifies valid manual capabilities, primary-register fallback, foreign seating exclusion, and restaurant-UUID lifecycle selection.
- Existing customer waypoint, wall-seat, persistence, service-registration, and seating-link regressions remain green.

## Phase 5: management screen and player feedback

The Restaurant Management screen will add a setup section containing:

- Layout mode.
- Room detected/manual status.
- Primary Door Bell.
- Door Bell count.
- Cash Register count.
- Linked chair/table count.
- Dine-in readiness.
- Takeout readiness.
- Invalid or missing blocks.
- Restricted-area count.

Planned controls:

- `Use Manual Layout`
- `Re-detect Room`
- `Set Primary Door Bell`
- `Unregister`
- `Highlight Registered Blocks`

Changing modes will not delete bindings. Explicit bindings remain available in either mode.

Feedback should use action-bar messages, tooltips, colorblind-friendly outlines, and concise errors. Examples:

- `Cash Register registered to Riverside Cafe.`
- `This block belongs to Market Stall 2.`
- `Only the restaurant owner can change its setup.`
- `The service block is more than 64 blocks from the Restaurant Sign.`
- `Takeout ready; dine-in needs at least one linked chair and table.`

### Phase 5 validation record

Validated on December 8, 2026:

```powershell
.\gradlew.bat check compileGameTestJava
.\gradlew.bat runGameTestServer
```

Result:

- Build successful; network protocol version bumped to `3`.
- Four direct Phase 5 integration checks passed through `checkManualRegistrationPhaseFive` (manual layout mode preservation, `OpenRestaurantManagementPacket` setup status round-trip, `RestaurantSetupActionPacket` round-trip, and unloaded-chunk safety).
- All 25 required Forge GameTests passed, including three dedicated Phase 5 runtime cases (`setupStatusCountsValidAndInvalidBlocks`, `modeSwitchPreservesBindingsAndRedetectsRoom`, `setupActionsEnforceOwnershipAndManageBindings`).

## Phase 6: migration, multiplayer, and performance validation

Validation must confirm:

- Existing enclosed restaurants operate without manual relinking.
- Existing menu, reputation, owner, and statistics data is unchanged.
- Unbound service placement near a `ROOM` restaurant retains current behavior.
- Explicit registration takes precedence over automatic proximity.
- Two adjacent restaurants cannot share service or seating markers.
- New packets check distance and ownership server-side.
- Network protocol version is bumped when new packets are introduced.
- Unloaded chunks are never force-loaded merely to validate a binding.
- Normal customer ticks do not scan large block volumes.
- Stale bindings are removed only when their chunk is loaded and the expected block is confirmed missing.

### Sign removal behavior

Removing a Restaurant Sign preserves the restaurant's configuration:

- Restaurant becomes inactive.
- Existing customers leave.
- Service bindings, seat-table links, and seating markers remain stored.
- Replacing the Restaurant Sign carrying the same UUID restores the restaurant.
- Invalid, missing, or overly distant (`> 64` blocks, `OUT_OF_RANGE`) bindings appear as setup warnings.

### Phase 6 validation record

Validated on December 8, 2026:

```powershell
.\gradlew.bat check compileGameTestJava
.\gradlew.bat runGameTestServer
```

Result:

- Build successful; network protocol version remains `3`.
- Five direct Phase 6 integration checks passed through `checkManualRegistrationPhaseSix` (pre-versioned save migration, sign-removal binding preservation & reactivation, `OUT_OF_RANGE` diagnostics, adjacent-restaurant exclusivity, and protocol version check).
- All 29 required Forge GameTests passed, including four dedicated Phase 6 runtime cases (`signRemovalPreservesConfigurationAndReactivationRestoresIt`, `signReplacedTooFarReportsOutOfRangeSetupWarnings`, `serverSetupActionsEnforceDistanceAndOwnership`, and `roomRefreshSkipsBlocksExplicitlyOwnedByManualRestaurant`).
- Existing waypoint, Phase 1-5 direct checks (25 checks total), and GameTest regressions remain green.

## Phase 7: restricted customer areas

Restricted areas are intentionally separate from the registration core.

### Area representation

Areas will be saved as bounded cuboids:

```text
RestrictedArea
├── area UUID
├── minimum corner
└── maximum corner
```

Proposed limits:

- Maximum 32 areas per restaurant.
- Configurable maximum area volume.
- Every corner within the restaurant binding range.

### Area tool workflow

1. Hold the Restaurant Area Tool.
2. Right-click the Restaurant Sign to select a restaurant.
3. Click the first corner.
4. Click the opposite corner.
5. Review a translucent red preview.
6. Confirm the restricted area.
7. Remove an area through sneak-click or the management screen.

### Pathfinding rules

- Only customers assigned to the owning restaurant avoid the area.
- Players and unrelated mobs are unaffected.
- Restricted areas are not physical barriers.
- Service interaction targets cannot be covered by a restricted area.
- Editing areas invalidates and recalculates affected customer paths.
- Customer spawn positions cannot be inside restricted areas.
- An unreachable setup produces a warning and does not spawn customers that are guaranteed to fail.

### Phase 7 validation record

Validated on December 8, 2026:

```powershell
.\gradlew.bat check compileGameTestJava
.\gradlew.bat runGameTestServer
```

Result:

- Build successful; network protocol version bumped to `4` with `RestrictedAreasPacket`.
- Four direct Phase 7 integration checks passed through `checkManualRegistrationPhaseSeven` (cuboid normalization, 32-area limit, persistence, `RestaurantConfig` fallback, tool selection NBT, packet round-trips, and protocol version check).
- All 33 required Forge GameTests passed, including four dedicated Phase 7 runtime cases (`areaToolWorkflowDefinesPreviewsAndRemovesArea`, `serviceInteractionTargetsCannotBeCovered`, `onlyOwningRestaurantCustomersAvoidRestrictedAreas`, and `unreachableSetupWarnsAndBlocksSpawningAndFiltersSpawnPositions`).
- Existing waypoint (7 checks) and Phase 1–6 direct checks (23 checks; 34 total across all direct tasks), plus GameTest regressions remain green.

## Automated validation commands

Run from the repository root on Windows PowerShell.

Compile and run normal checks:

```powershell
.\gradlew.bat check
```

Compile the GameTest source set:

```powershell
.\gradlew.bat compileGameTestJava
```

Run the dedicated GameTest server:

```powershell
.\gradlew.bat runGameTestServer
```

Expected Phase 1 result:

- Gradle exits with code `0`.
- `checkManualRegistrationPhaseOne` reports four passed integration checks.
- Existing waypoint and GameTest coverage remains green.

Expected Phase 2 result:

- `checkManualRegistrationPhaseTwo` reports two passed integration checks.
- Main, direct-test and GameTest source sets compile.

Expected Phase 3 result:

- `checkManualRegistrationPhaseThree` reports three passed integration checks.
- `SeatingOutlineGameTests.manualRestaurantOwnsSharedTableLinks` compiles.

Expected Phase 4 result:

- `checkManualRegistrationPhaseFour` reports five passed integration checks.
- The Phase 4 capability, fallback, ownership, and UUID-lifecycle GameTests compile.
- `runGameTestServer` reports all 22 required tests passed.

When `runGameTestServer` has access to all Minecraft runtime assets:

- `ManualRegistrationPhaseOneGameTests` passes three tests.
- `SeatingOutlineGameTests.markerRestaurantOwnershipRoundTrip` passes.
- `SeatingOutlineGameTests.manualRestaurantOwnsSharedTableLinks` passes.

## Manual regression checklists

### Phase 1 enclosed-room regression

This verifies that existing enclosed restaurants still work and that saving does not damage them.

#### Start a development client

```powershell
.\gradlew.bat runClient
```

#### Give test items

In a creative test world with commands enabled:

```mcfunction
/give @s restaurantmanager:restaurant_sign 2
/give @s restaurantmanager:door_bell 2
/give @s restaurantmanager:cash_register 2
/give @s restaurantmanager:table_link_tool 1
/give @s restaurantmanager:restaurant_menu 1
```

#### Existing-room regression

1. Build a closed room with at least a 3 x 3 x 3 air interior.
2. Place the Restaurant Sign facing away from the room.
3. Place a Door Bell and Cash Register inside or near the detected layout.
4. Link a chair to a table.
5. Sneak-right-click the sign and open the restaurant.
6. Run:

```mcfunction
/save-all flush
```

7. Leave the world, reopen it, and inspect the restaurant.

Expected behavior:

- The room is detected exactly as before.
- The management screen opens.
- Restaurant name, menus, reputation, and statistics remain intact.
- The Door Bell and Cash Register still function.
- The chair/table outline and connection remain available.
- Customers still use the existing room workflow.

#### Ownership regression with two rooms

1. Build two separate enclosed restaurants at least 25 blocks apart.
2. Give each restaurant a Door Bell and Cash Register.
3. Save and reload the world.
4. Open both restaurants.

Expected behavior:

- Each restaurant keeps its own primary service positions.
- Removing a service block from one restaurant does not clear the other restaurant's binding.
- Customers do not change restaurants merely because the world was reloaded.

### Phase 2 outdoor registration checklist

#### Create a manual draft

1. Move to a flat outdoor area with no enclosed room behind the intended sign.
2. Place a Restaurant Sign.
3. Sneak-right-click it with an empty hand.

Expected behavior:

- The placement message says that no enclosed room was detected and a manual draft was created.
- The message explains how to select the sign with a Cash Register or Door Bell.
- The management screen opens because the sign owns an active restaurant record.
- The restaurant starts closed.

#### Select a restaurant

1. Hold a Cash Register.
2. Right-click the outdoor Restaurant Sign without sneaking.
3. Hover over the Cash Register stack in the inventory.

Expected behavior:

- The action bar says that the restaurant was selected.
- The item has an enchantment-style glint.
- The tooltip contains the restaurant name and sign coordinates.
- No Cash Register is placed beside the sign.

Repeat with a Door Bell. Each item type stores its own selected restaurant on its stack.

#### Register newly placed blocks

1. With the selected Cash Register stack, place a Cash Register within 64 blocks of the sign.
2. With the selected Door Bell stack, place a Door Bell within 64 blocks.

Expected behavior:

- The action bar confirms each registration and restaurant name.
- The placed block remains in the world.
- Reusing the selected stack can register additional blocks.
- Placing an unselected service stack near a manual sign does not register it automatically.

#### Register an existing block

1. Place an unselected Cash Register before selecting a restaurant, or clear the selection first.
2. Select the manual restaurant again with another Cash Register stack.
3. Right-click the existing Cash Register while holding the selected stack.

Expected behavior:

- The existing block is registered.
- A second block is not placed beside it.

#### Unregister without breaking

1. Hold a Cash Register item.
2. Sneak-right-click a registered Cash Register.
3. Repeat with a Door Bell item and registered Door Bell.

Expected behavior:

- The action bar confirms unregistration.
- The physical service block remains in the world.
- Sneak-right-clicking an unregistered block reports that it is not registered.

#### Clear an item selection

1. Hold a selected Cash Register or Door Bell.
2. Sneak-right-click any Restaurant Sign.
3. Inspect the item tooltip.

Expected behavior:

- The action bar says `Restaurant selection cleared.`
- The glint and bound-restaurant tooltip disappear.
- The stack returns to the instruction `Right-click a Restaurant Sign to select it.`

#### Distance validation

1. Select the manual sign with a service item.
2. Move more than 64 blocks from the sign. A convenient command is:

```mcfunction
/tp @s ~65 ~ ~
```

3. Place the selected service block.

Expected behavior:

- The block is placed but remains unregistered.
- The action bar reports that service blocks must be within 64 blocks of the sign.
- Returning within range and right-clicking that block with the selected matching item registers it.

#### Reassign between owned restaurants

1. Create two outdoor manual Restaurant Signs owned by the same player.
2. Register a Cash Register to the first restaurant.
3. Select the second sign with a Cash Register stack.
4. Right-click the first restaurant's registered Cash Register.

Expected behavior:

- The register moves to the second restaurant's ownership if it is within 64 blocks of the second sign.
- It no longer belongs to the first restaurant.
- A player who does not own the original restaurant cannot perform this reassignment.

#### Persistence and linked-sign restoration

1. Register at least one Cash Register and Door Bell.
2. Run:

```mcfunction
/save-all flush
```

3. Leave and reopen the world.
4. Select the same sign and interact with the registered blocks.
5. In survival, break the Restaurant Sign, pick up the linked sign, and place it outdoors again.

Expected behavior:

- The restaurant name and service bindings survive world reload.
- The linked sign reactivates the same restaurant record and remains in manual mode.
- The reactivated manual restaurant is closed.

#### Multiplayer ownership protection

1. Have the owner register a Cash Register or Door Bell.
2. Have another non-owner player try to select the sign, unregister the block, reassign it, and break it.

Expected behavior:

- Sign selection is denied.
- Unregistration and reassignment are denied.
- Breaking the registered block is canceled.
- The original binding remains unchanged.

### Former Phase 3 limitation

Resolved in Phase 4. Manual restaurants can open when they advertise at least one valid customer capability. Invalid setups remain closed and explain that takeout needs a Cash Register while dine-in needs a Door Bell plus a linked chair/table.

## Final acceptance criteria

The complete feature is ready when:

- A player can create and operate an outdoor restaurant without any enclosed room.
- Existing room restaurants require no migration action from players.
- Door Bells and Cash Registers can be selected, registered, reassigned, and removed independently.
- The Chair/Table Link Tool manages only restaurant-owned seating.
- Adjacent restaurants never borrow service points or seating.
- Dine-in and takeout spawning reflects actual restaurant capability.
- Restarting the game preserves every registration.
- Unauthorized players cannot modify restaurant setup.
- Removing blocks or signs cleans or suspends state safely.
- Restricted areas route customers around player-defined spaces without affecting other entities.
