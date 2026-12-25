# **Complete project architecture and code walkthrough**

*Last checked against the source: 17 December 2026 (Ecohaven `d995016`, Ecology `aed6aeb`), plus the uncommitted fixes made the same day (including feature ordering, ground-object recolouring, grove trees, the shelter tick changes, population limits, datapack profiles and fox predation). Updated 18 December 2026: Ecohaven no longer requires Ecology (section 6, "Dependency between the projects"), and plant selection responds to terrain, climate, ground, forest edges and shelter (3.7, 3.10), plus a large-scale lushness noise (3.10a) that also scales ground details (3.15). Updated 20 December 2026: coastal zonation, with trees thinning towards exposed coasts and scrub in their place (3.15a). Updated 25 December 2026: level-ground-only categories and footing for every ground object; the user's stone sets and biome rock profiles, ore traces in rocks, and more moss on rocks in wet biomes.*

The two mods form two complementary parts of the same ecosystem project:

- [**Ecology**](https://github.com/ivaninnocent3-droid/Ecology) controls animal behaviour and survival: needs, breeding, herds, threat responses, recognition and related systems.
    
- [**Ecohaven**](https://github.com/ivaninnocent3-droid/Ecohaven) controls the environment: tree distribution, woodland ground cover, biome-specific vegetation, ground objects such as fallen logs and rocks, small ground details, world-generation features and vegetation growth after world generation.
    

They are separate Fabric mods, and each runs on its own: Ecology is an optional companion for Ecohaven (it adds the patched grass that Ecohaven lays on forest floors). That gives the project a useful separation of responsibilities: one mod governs the animals, the other governs the landscapes they inhabit.

This document distinguishes between **implemented code**, **behaviour that the code is designed to produce**, and **ideas in the wider world-generation plan that have not yet been implemented**. That distinction matters because the plans include much larger features—continents, toroidal worlds and progression—that should not be mistaken for existing code.

## **1. The overall architecture**

**Minecraft + Fabric**

Game engine, registries, world, entities, events and data generation

## **Ecology**

**Animal systems**

- Needs and survival
    
- Herd organisation
    
- Threat detection
    
- Alarm propagation
    
- Recognition and intelligence
    
- Natural breeding
    
- Animal spawning
    
- Shelter
    

## **Ecohaven**

**World and vegetation**

- Tree profiles and templates
    
- Custom tree placement
    
- Woodland surface features
    
- Template-based ground objects (logs, stumps, wood piles, rocks, boulders)
    
- Small ground details (moss, mushrooms, stones, soil, mud, clay)
    
- Biome vegetation profiles
    
- Vegetation patches
    
- Runtime vegetation growth
    
- Reduced leaf litter
    

**Shared ecosystem**

Animals live, feed, breed and react to the habitats generated and maintained by the world systems.

A key architectural point is that these are not one large mod with two folders. Each has its own entrypoint, metadata, registries and lifecycle. Fabric loads them independently, and either can be installed without the other.

## **2. Ecology — animal behaviour and survival**

The main entrypoint is [`Ecology.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/Ecology.java) (repository: [Ecology](https://github.com/ivaninnocent3-droid/Ecology)).

Its `onInitialize()` method registers the systems in roughly this order:

1. Animal needs.
    
2. The custom patched-grass block.
    
3. Need initialisation and survival events.
    
4. Commands.
    
5. Herd events and herd ticking.
    
6. Shelter management.
    
7. Individual threat detection.
    
8. Animal spawning changes.
    
9. Natural breeding.
    

Most of the actual behaviour is separated into packages, with mixins used to attach the new behaviour to Minecraft's existing animal classes.

### **2.1 Animal needs: hunger and thirst**

Relevant files:

- [`NeedManager.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/need/NeedManager.java)
    
- [`NeedType.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/need/NeedType.java)
    
- [`NeedState.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/need/NeedState.java)
    
- [`NeedEvents.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/need/NeedEvents.java)
    
- [`SurvivalEvents.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/need/SurvivalEvents.java)
    

This is the foundation of the animal survival system.

The `NeedType` enum defines the two implemented needs:

|Setting|Hunger|Thirst|
|---|---|---|
|Maximum|100|100|
|Starting value|70|70|
|Ticks per point of decay|1,200|1,200|

Each animal has a `NeedState` for each need. It contains:

- `value`: current hunger or thirst.
    
- `lastUpdated`: the last game tick at which the value was processed.
    
- `paused`: whether decay is paused.
    
- `decayProgress`: fractional progress towards losing another point.
    

The state is stored using Fabric's persistent entity attachments. That means the values are associated with the animal and survive saving and reloading the world.

**How decay works**

`NeedManager.advance()` uses elapsed game ticks rather than simply subtracting one point every time the event fires.

`ShelterManager` calls it once a second (every 20 ticks) for every animal it tracks. Because decay is elapsed-time based, the totals are the same as advancing every tick. `NeedManager.set()` (used when eating, grazing and drinking) keeps the time not yet applied, so throttling never skips decay.

It calculates:

```
long elapsed = currentTime - state.lastUpdated();
long progress = state.decayProgress() + elapsed * rate;
long progressPerPoint = type.ticksPerPoint() * NORMAL_RATE;

long pointsLost = progress / progressPerPoint;
long remainingProgress = progress % progressPerPoint;
```

There are two decay rates:

- Normal conditions: 4 progress units per tick.
    
- Proper shelter: 1 progress unit per tick.
    

Because the amount required to lose a point is 4,800 progress units, normal decay works out to one point per 1,200 ticks. Properly sheltered animals lose points four times more slowly.

The system also supports pausing and resuming individual needs.

**Which animals receive needs?**

`NeedEvents` starts hunger and thirst tracking when an `Animal` entity loads. Player-owned animals (`PlayerOwned`: any tamed `TamableAnimal` such as wolves, plus tamed horses, donkeys, mules and llamas) are exempt in `NeedManager`. They report full needs, so they can't starve in a pen. They also skip the night-time shelter search, herd membership (a tamed animal leaves its wild herd) and natural breeding.

`SurvivalEvents` checks animals every 20 ticks. If either hunger or thirst reaches zero, the animal receives one point of starvation damage.

It walks only `NeedTrackedAnimals`: a per-level set of loaded animals with tracked needs, filled by `NeedEvents` on entity load (after the needs are started) and emptied on unload. It iterates a copy, because the damage can kill. `NaturalBreedingManager` uses the same set.

This is important because it makes hunger and thirst actual survival mechanics rather than just displayed values.

### **2.2 Food, grazing and plant consumption**

Relevant files:

- [`FoodProfiles.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/food/FoodProfiles.java)
    
- [`VegetationFoods.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/food/VegetationFoods.java)
    
- [`VegetationFinder.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/food/VegetationFinder.java)
    
- [`GrazingManager.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/food/GrazingManager.java)
    
- [`SeekFoodGoal.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/food/SeekFoodGoal.java)
    

The food system is based on diets and food sources.

|Animal|Diet|Food sources|
|---|---|---|
|Sheep|Herbivore|Vegetation|
|Cow|Herbivore|Vegetation|
|Chicken|Omnivore|Vegetation, small prey|
|Pig|Omnivore|Vegetation, small prey|
|Wolf|Carnivore|Dropped items, small prey, large prey|
|Horse, donkey, mule, llama|Herbivore|Vegetation|
|Mooshroom|Herbivore|Vegetation, plus mycelium and mushrooms|

Mooshrooms have their own extra foods in `VegetationFoods`. They graze mycelium (nutrition 3) without changing it, so mushroom islands are never stripped bare, and they eat brown and red mushrooms (nutrition 6). Without this they would starve on grassless mushroom islands.

These profiles describe what animals can eat. The actual food entries are defined separately.

**Implemented vegetation food**

|Food block|Hunger restored|Result after eating|
|---|---|---|
|Grass block|4|Ecology patched grass|
|Tall grass|10|Short grass|
|Short grass|6|Air|
|Bush|8|Air|
|Patched grass|1|Dirt|

Chickens also have a special pecking behaviour: they can obtain a small amount of nutrition from suitable ground without necessarily changing the block.

This creates a vegetation-consumption cycle:

**Grass and vegetation**

Available food

Animal grazes

**Vegetation is reduced or removed**

The animal receives hunger restoration

Ground gradually recovers

**Patched grass recovers into normal grass**

`VegetationFinder` searches around the animal for edible blocks. It checks already-loaded chunks, identifies food, and sorts candidates using distance and nutrition. It then tries pathfinding against the best candidates rather than blindly sending the animal to the nearest block.

`SeekFoodGoal` controls the actual eating process:

1. Checks hunger.
    
2. Decides whether to seek food urgently or perform routine grazing.
    
3. Finds an available food source.
    
4. Navigates to an approach position.
    
5. Starts an eating action.
    
6. Consumes the vegetation partway through the animation.
    
7. Restores hunger.
    
8. Applies a grazing cooldown.
    

Urgent food-seeking begins at hunger 60 or below. Above that, routine grazing is probabilistic, with the chance increasing as hunger falls.

The actual block transformation and hunger restoration are handled by `GrazingManager`. It checks that the food still exists before changing it, so an animal cannot eat a block that has disappeared while it was travelling.

### **2.3 Forage exploration**

Relevant files:

- [`ForageExplorationManager.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/food/ForageExplorationManager.java)
    
- [`VegetationQualityScanner.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/food/VegetationQualityScanner.java)
    
- [`ForageExplorationGoal.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/food/ForageExplorationGoal.java)
    

This system deals with a larger problem than finding one plant.

An animal might be surrounded by grass but still be in an area that cannot sustainably feed it. The forage system therefore evaluates the quality of the surrounding area.

`VegetationQualityScanner`:

- Scans a radius of 16 blocks.
    
- Checks a vertical range of four blocks above and below its centre.
    
- Looks for vegetation the animal can eat.
    
- Weights food according to its distance.
    
- Uses the food's nutrition value to calculate its contribution.
    

It then compares the total score with a population-dependent minimum:

\[ \text{Minimum score}=18+8(\text{animal count}-1) \]

A larger herd consequently needs a more productive area than a solitary animal.

When the area is insufficient, `ForageExplorationManager` looks for a better destination:

- Searches at distances of 32 and 48 blocks.
    
- Examines eight directions at each distance.
    
- Scores candidate areas.
    
- Avoids recently visited destinations.
    
- Performs pathfinding on only a small number of the best candidates.
    

The state is associated with either an individual animal or its herd. This means members of the same herd can share an exploration destination rather than each independently deciding where to go.

Shelter behaviour takes priority over forage exploration.

### **2.4 Water-seeking and drinking**

Relevant files:

- [`SeekWaterGoal.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/water/SeekWaterGoal.java)
    
- [`WaterFinder.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/water/WaterFinder.java)
    
- [`HerdWaterMemory.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/water/HerdWaterMemory.java)
    
- [`DrinkingCalculator.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/water/DrinkingCalculator.java)
    
- [`WaterExplorationGoal.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/water/WaterExplorationGoal.java)
    

The water system is more involved than simply searching for a water block.

`SeekWaterGoal` starts searching when thirst reaches 60 or lower.

It first checks whether the herd knows of a usable water source. If there is no usable known source, it searches locally.

`WaterFinder`:

1. Finds full water blocks in the search radius.
    
2. Groups connected water blocks into water bodies.
    
3. Examines possible drinking positions.
    
4. Checks whether the animal can reach those positions.
    
5. Considers drinking from the bank or from shallow water, depending on the animal.
    
6. Limits how many water bodies and paths it evaluates.
    

A failed or unreachable water source can be placed on cooldown, avoiding repeated pathfinding attempts towards the same unusable destination.

**Herd water memory**

When an animal successfully reaches water and begins drinking, `HerdWaterMemory` records the source for its herd.

The memory:

- Lasts 1,200 ticks.
    
- Is only shared with herd members within 64 blocks.
    
- Does not force-load an unloaded water-source chunk.
    
- Is discarded if the source is no longer valid.
    

`DrinkingCalculator` determines how much thirst the animal should restore during a drinking session. The amount depends on how thirsty it is, with a maximum of 40 points and a minimum of 5 when drinking is necessary. Each point takes 20 ticks.

**Water exploration**

If an animal is thirsty but cannot find water nearby, `WaterExplorationGoal` allows it to search further away.

It uses short movement legs, a limited memory of recently explored places, and a weak preference for directions where rivers or oceans may be present. The biome hint is deliberately imperfect: the animal is not given the exact location of water.

This is intended to make exploration look more natural than an animal walking directly towards a water source it should not know about.

### **2.5 Shelter-seeking**

Relevant files:

- [`ShelterManager.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/shelter/ShelterManager.java)
    
- [`ShelterFinder.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/shelter/ShelterFinder.java)
    
- [`ShelterProfiles.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/shelter/ShelterProfiles.java)
    
- [`SeekShelterGoal.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/shelter/SeekShelterGoal.java)

Like `HerdTicker`, `ShelterManager` never walks every entity in the level. It keeps a per-level set of loaded animals by UUID, filled from the Fabric `ENTITY_LOAD` and `ENTITY_UNLOAD` events. The set holds animals with a shelter profile, herdable animals (herd members are looked up in it by UUID) and animals with tracked needs. Unloading an animal also drops its individual shelter state.
    

Shelter-seeking is based on the world's clock. The manager considers the period from 12,000 to 23,000 ticks of the day to be shelter time.

Animals can search individually or as a herd.

`ShelterFinder` scans an area around the animal or herd and checks whether a position is suitable:

- The floor must be sturdy.
    
- The floor, feet and head positions must be free of fluid.
    
- The animal needs sufficient clear space.
    
- A solid roof must exist above the resting position.
    

For a herd, it attempts to find enough individual resting positions for all its members. It scores candidate shelter areas based on capacity and distance, then assigns each member a position.

Searches are retried after 200 ticks. If the maximum search time of 6,000 ticks is reached without finding a suitable shelter, the animal or herd settles at its current location as a fallback.

Herds of a species with no shelter profile (currently only wolves) are skipped and kept out of shelter mode. Before this was fixed, such herds were marked as sheltering every night, which switched off herd cohesion and forage exploration until morning.

The shelter system also connects back to the needs system. Hunger and thirst decay more slowly only if the animal:

1. Has a roofed shelter target.
    
2. Has an assigned position.
    
3. Has actually reached that position.
    
4. Is still in a valid shelter location.
    

Simply being underneath a tree does not automatically count as shelter.

The current shelter profiles cover sheep, cows, pigs, chickens and horses. Wolves are deliberately excluded: shelter time is night, when they should remain free to hunt.

### **2.6 Herds and group organisation**

Relevant files:

- [`Herd.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/herd/Herd.java)
    
- [`HerdRegistry.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/herd/HerdRegistry.java)
    
- [`HerdManager.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/herd/HerdManager.java)
    
- [`HerdProfiles.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/herd/HerdProfiles.java)
    
- [`HerdTicker.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/herd/HerdTicker.java)
    
- [`HerdCohesionGoal.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/herd/HerdCohesionGoal.java)
    
- [`HerdEvents.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/herd/HerdEvents.java)
    

This is one of the most important architectural systems in Ecology.

**Herd species**

|Species|Max herd size|Herd goal from|
|---|---|---|
|Sheep|50|`SheepMixin`|
|Cow|50|`CowMixin` (`AbstractCow`)|
|Mooshroom|20|`CowMixin` (`AbstractCow`)|
|Pig|20|`PigMixin`|
|Chicken|20|`ChickenMixin`|
|Wolf|12|`WolfMixin`|
|Horse|50|`AbstractHorseMixin`|
|Donkey|12|`AbstractHorseMixin`|
|Mule|8|`AbstractHorseMixin`|
|Llama|12|`AbstractHorseMixin`|

All except sheep share the same placeholder join, leave and comfort tuning (`HerdProfiles.standard`); sheep spell theirs out with the same values. Every herd species also has food and shelter profiles except wolves, which hunt at night instead. Tamed animals leave their herd and never join one (`PlayerOwned`). Camels and goats run on vanilla's Brain AI rather than goals, so this goal-based system can't steer them yet. Trader llamas and skeleton/zombie horses are deliberately excluded.

A `Herd` represents a group of animals of one species. It contains:

- A unique herd UUID.
    
- The entity type/species.
    
- A collection of member UUIDs.
    
- Pending player-related reactions.
    
- Runtime shelter information.
    
- A cached centre and radius.
    

The herd's persistent data is deliberately separated from its runtime calculations.

For example, the centre of a herd is not saved. It is recalculated from currently loaded members because a saved centre could become inaccurate while the animals move.

**HerdRegistry**

`HerdRegistry` is the single source of truth for herd membership in each dimension.

It stores:

```
Herd UUID → Herd
Animal UUID → Herd UUID
```

The second map is rebuilt when saved data is loaded. This makes it quick to find the herd of an animal without scanning every herd.

Changes to membership go through the registry, which calls `setDirty()` so Minecraft knows the data needs saving.

The minimum viable herd size is currently two.

**HerdManager**

`HerdManager` contains the rules for interacting with herds:

- Finding an animal's herd.
    
- Forming a herd around a founder.
    
- Adding and removing members.
    
- Calculating the centre and radius.
    
- Counting loaded members.
    
- Sharing player-related incidents.
    

The centre and radius are refreshed at most every 20 ticks.

**HerdTicker**

`HerdTicker` handles automatic herd formation and membership changes.

It tracks loaded herdable animals instead of scanning every entity in the level on every tick.

Each tracked animal gets a check every 40 ticks, staggered by its entity ID.

The current herd profiles are:

|Species|Maximum size|
|---|---|
|Sheep|50|
|Cow|50|
|Pig|20|
|Chicken|20|
|Wolf|12|
|Horse|50|

The general rules are:

- Animals can join a nearby herd of their own species.
    
- Herdless animals can form a new herd with nearby animals.
    
- Join and formation chances are probabilistic.
    
- Animals can leave when they stray sufficiently far from their herd.
    
- Animals receive a rejoin cooldown after leaving.
    

There are also exceptions. For example, an animal exploring for food is not randomly removed from its herd just because it has wandered away. A thirsty animal exploring for water is also strongly discouraged from leaving.

**HerdCohesionGoal**

This is the movement side of the herd system.

It does not force all members to stand on one exact position. Instead:

- Animals can wander freely within their comfort radius.
    
- Cohesion activates when an animal strays sufficiently far.
    
- The animal is directed towards an area inside the herd.
    
- A small random offset prevents all animals piling onto the same point.
    

Shelter-seeking and food exploration take priority over cohesion.

### **2.7 Herd alarms and threat detection**

Relevant files:

- [`HerdAlarmTicker.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/herd/HerdAlarmTicker.java)
    
- [`IndividualThreatTicker.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/temperament/IndividualThreatTicker.java)
    
- [`Threat.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/temperament/Threat.java)
    
- [`ThreatManager.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/temperament/ThreatManager.java)
    
- [`FleeGoal.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/temperament/FleeGoal.java)
    

There are two threat-detection paths.

**Individual threat detection**

`IndividualThreatTicker` tracks supported animals and periodically checks for nearby players.

It:

- Checks within 12 blocks.
    
- Ignores creative and spectator players.
    
- Uses animal-specific reaction rules.
    
- Skips animals already belonging to a herd, because the herd alarm system handles them.
    

Threat checks are staggered over time rather than being performed simultaneously for every animal.

**Herd alarms**

`HerdAlarmTicker` gives a herd a more collective response.

When a player approaches:

1. The system detects the player near the herd.
    
2. It identifies the nearest animals that should react.
    
3. Up to three initial responders receive a threat.
    
4. The alarm spreads gradually to nearby herd members.
    
5. Each newly alerted member receives the same threat position.
    

The propagation checks occur every four ticks, and animals must be within eight blocks of an already-alerted member to receive the alarm.

The alarm can be refreshed while the player continues approaching. It is not meant to make every animal in a herd instantly react to a player standing far away.

**FleeGoal**

`FleeGoal` turns a stored threat into movement.

The animal initially chooses a direction away from the threat, but herd members can influence that direction.

It can use:

- The collective flee direction from the initial responders.
    
- The movement direction of other alerted herd members.
    
- A species' intelligence value to determine how strongly it follows the herd.
    
- Random directional variation to avoid perfectly synchronised movement.
    

The intended result is coordinated but imperfect flight: animals tend to flee together without becoming one rigid formation.

### **2.8 Temperament and animal intelligence**

Relevant files:

- [`AnimalTemperament.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/temperament/AnimalTemperament.java)
    
- [`AnimalThreatRules.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/temperament/AnimalThreatRules.java)
    
- [`AnimalResponse.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/temperament/AnimalResponse.java)
    
- [`AnimalIntelligence.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/intelligence/AnimalIntelligence.java)
    

These systems give different species different personalities.

Current fearfulness values:

|Species|Fearfulness|Avoidance distance|
|---|---|---|
|Chicken|4|12|
|Sheep|3|8|
|Cow|1|3|
|Pig|2|5|
|Wolf|2|5|

The fearfulness value affects whether an animal reacts to a running or approaching player and whether sneaking is required for a quiet approach.

An animal's effective fearfulness is also affected by its recognition and relationship with the player.

The system has three response states:

- `COMFORTABLE`
    
- `WARY`
    
- `FLEE`
    

A player with a sufficiently negative relationship can cause an animal to become wary or flee, depending on the animal's recognition of that player.

The `TemptGoalMixin` also changes how vanilla temptation behaviour scares animals. Supported animals are less likely to be scared by a player who is crouching, depending on their effective fearfulness.

**Intelligence values**

|Species|Learning rate|
|---|---|
|Chicken|1|
|Sheep|2|
|Cow|2|
|Pig|3|
|Wolf|5|

These values are currently used by recognition gains, shared herd learning and herd-flight coherence. They provide a basic species-specific measure rather than a full cognitive simulation.

### **2.9 Recognition, familiarity and relationships**

Relevant files:

- [`RecognitionManager.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/recognition/RecognitionManager.java)
    
- [`RecognitionState.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/recognition/RecognitionState.java)
    
- [`RecognitionInteraction.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/recognition/RecognitionInteraction.java)
    

This system tracks how familiar an animal is with each player, separately from whether it likes that player.

Each player-animal relationship has two values:

|Value|Range|Meaning|
|---|---|---|
|Recognition|0–100|How familiar the animal is with the player|
|Relationship|-100 to 100|How positively or negatively the animal regards the player|

The implemented interaction definitions are:

|Interaction|Recognition strength|Relationship change|
|---|---|---|
|Feeding|+3|+5|
|Breeding|+2|+3|
|Hitting|+5|-15|
|Healing|+4|+10|

Recognition strength is multiplied by the animal's learning rate.

The system also shares weaker versions of interactions with loaded herd members. This means an animal can learn about a player through the experiences of other members of its herd.

Recognition decays over time, but higher recognition values take progressively longer to decay. Relationship values are not reduced by that recognition-decay calculation.

The following mixins connect recognition to actual gameplay:

- Feeding an animal.
    
- Directly hitting an animal.
    
- Breeding an animal with a player responsible for the interaction.
    
- Healing horses and tameable animals.
    

This is the basis for animals gradually becoming more familiar with regular players while retaining negative memories of hostile players.

### **2.10 Natural breeding**

Relevant files:

- [`NaturalBreedingManager.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/breeding/NaturalBreedingManager.java)
    
- [`AnimalBreedingMixin.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/mixin/AnimalBreedingMixin.java)
    
- [`PopulationLimits.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/breeding/PopulationLimits.java)
    

This is separate from the usual player-triggered breeding system.

Every 200 ticks, the manager checks eligible animals for potential partners. It walks only `NeedTrackedAnimals` (2.1), because animals without tracked needs can never qualify. Partners are still found with a bounding-box query around each eligible adult.

The requirements include:

- Both animals must be alive and adults.
    
- They must be the same entity type.
    
- Both must have tracked needs.
    
- Both hunger and thirst must be at least 85.
    
- Neither can be in love already.
    
- Neither can be within its breeding cooldown.
    
- A partner must be within six blocks.
    

If a suitable pair is found, there is a 0.5% chance per check. When that roll succeeds, `PopulationLimits` checks how many living animals of the same type are within the species' radius. If that count has reached its `maxNearby`, the pair doesn't breed. Wild populations therefore level off instead of growing without limit.

|Species|Radius|Max nearby|
|---|---|---|
|Sheep|32|24|
|Cow|32|20|
|Mooshroom|32|16|
|Pig|32|12|
|Chicken|24|16|
|Wolf|48|8|
|Fox|40|6|
|Horse|32|16|
|Donkey|32|10|
|Llama|32|12|
|Mule|32|0 (never; mules are sterile)|
|Anything else|32|16|

For most species the manager starts vanilla love mode, and vanilla handles the actual mating and offspring creation. Equines (horses, donkeys, llamas) are the exception, because vanilla's `AbstractHorse.canParent()` requires the animal to be tamed, so love mode never produces a foal for a wild one. For them the manager calls `spawnChildFromBreeding` directly, which still runs vanilla's offspring and cooldown logic.

The mixin records a 48,000-tick cooldown after breeding, which is 40 minutes of game time.

This is a useful architectural choice: Ecology decides when natural breeding should begin, but Minecraft still performs the actual breeding process.

### **2.11 Predation (wolves and foxes)**

Relevant files:

- [`HuntTargetGoal.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/predation/HuntTargetGoal.java)
    
- [`PredatorProfiles.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/predation/PredatorProfiles.java)
    
- [`PredationManager.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/predation/PredationManager.java)
    
- [`PreyProfiles.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/food/PreyProfiles.java)
    
- [`WolfMixin.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/mixin/WolfMixin.java), [`FoxMixin.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/mixin/FoxMixin.java)
    

Wild predators have a hunger-driven hunting system. Each predator has a `PredatorProfile`:

|Predator|Hunts below hunger|Hunger per kill|Prey|
|---|---|---|---|
|Wolf|60|30|Everything in `PreyProfiles`|
|Fox|60|25|Chickens and rabbits|

The `WolfMixin` removes vanilla's natural animal-targeting goal and installs `HuntTargetGoal`. The `FoxMixin` replaces the fox's chicken/rabbit target goal (`landTargetGoal`) with `HuntTargetGoal`, so foxes now hunt only when hungry. Foxes have a carnivore food profile (small prey, dropped items), so they get tracked needs, water-seeking and the other shared goals. Food a fox eats from its mouth restores 5 hunger per point of nutrition.

The hunting goal:

- Only works for animals that aren't player-owned (tamed or trusted).
    
- Only activates when hunger is below the profile threshold.
    
- Never targets player-owned animals.
    
- Still uses Minecraft's normal target-selection and combat systems.
    

When a wild predator kills one of its prey, the `LivingEntityMixin`:

1. Recognises the predation kill.
    
2. Marks the prey in `PredationManager`.
    
3. Restores the profile's hunger per kill to the predator.
    

The `EntityMixin` then filters meat-tagged item drops from prey marked as predation kills. The marker is cleared after death loot has been processed.

The intention is to make predation a meaningful source of food without leaving the same meat drops that would be available from an ordinary player kill.

`PreyProfiles` (formerly `LargePreyProfiles`) maps each prey species to a `PreyRemainsType`: sheep (wool), cow, mooshroom, horse, donkey and mule (leather), chicken (feathers), and pig, rabbit and fox (none). Llamas are deliberately absent, because vanilla wolves avoid llamas.

### **2.11a Datapack profiles**

Relevant files: [`ProfileTable.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/data/ProfileTable.java), [`EcologyData.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/data/EcologyData.java)

Ecology's profiles are Java defaults that a datapack can override per key. Each `ProfileTable` keeps its built-in map and, on every resource reload (world load or `/reload`), merges JSON files on top of it. Files are applied in sorted file-id order. A file whose key is already present replaces that entry, and `"disabled": true` removes the entry. A file that fails to parse is logged and skipped. The rest of the code still calls the same static `get(...)` methods.

|Directory (under `data/<namespace>/`)|Key|Fields|
|---|---|---|
|`ecology/food_profiles`|`entity`|`diet`, `food_sources`|
|`ecology/herd_profiles`|`entity`|`max_size`, `join_range`, `max_join_chance`, `form_range`, `form_chance`, `comfort_radius`, `comfort_per_member`, `leave_range`, `max_leave_chance`, `rejoin_cooldown_ticks`|
|`ecology/shelter_profiles`|`entity`|`search_radius`, `area_radius`, `vertical_search_range`, `minimum_capacity`|
|`ecology/prey_profiles`|`entity`|`remains`|
|`ecology/predator_profiles`|`entity`|`hunt_below_hunger`, `hunger_per_kill`, optional `prey` (list)|
|`ecology/population_limits`|`entity`|`radius`, `max_nearby`|

Enums are written in lower case (for example `"diet": "carnivore"`). For example, `data/mypack/ecology/population_limits/sheep.json`:

```json
{ "entity": "minecraft:sheep", "radius": 32, "max_nearby": 40 }
```

Goals are installed when an entity is created, so food and herd changes that add a new species apply to entities created after the reload. Values for species that already have a profile apply straight away. Ecohaven has the same system for its runtime profiles (3.1).


### **2.12 Custom grass and ground recovery**

Relevant files:

- [`ModBlocks.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/block/ModBlocks.java)
    
- [`PatchedGrassBlock.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/block/PatchedGrassBlock.java)
    
- [`SpreadingSnowyBlockMixin.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/mixin/SpreadingSnowyBlockMixin.java)
    
- [`EcologyClient.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/client/java/com/innspectre/ecology/client/EcologyClient.java)
    

Ecology adds one custom block: `ecology:patched_grass`.

It is based on the properties of vanilla grass, but its behaviour is different.

**Light** ([`GrassLight.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/block/GrassLight.java)). Grass and patched grass judge light from the **stored** sky and block light above them, read above a snow layer if one lies on the grass. These values don't depend on the time of day, so night changes nothing. The usual `getMaxLocalRawBrightness` includes sky darkening and would have made all open grass look dark every night.

|Exposure|Meaning|
|---|---|
|Open|Full skylight (15): nothing above but plants, glass and the like. Leaves dim skylight by 1, so a canopy already counts as shade|
|Shaded|Less than full skylight, but light of at least 4 (sky or block): canopy, overhangs, roofs|
|Dark|Light below 4: a solid block on top, caves|

**Grass** (`SpreadingSnowyBlockMixin`, which replaces vanilla's random tick entirely):

- Open: stays grass. On a forest floor outside a clearing it turns patched (1 in 48 per random tick).
- Shaded: turns patched (1 in 48).
- Dark: turns patched faster (1 in 16), and patched grass then dies back to dirt.
- Spreading (1 in 16, unless dark): up to four nearby dirt blocks that are dry with air above. Open dirt becomes grass (forest floor outside a clearing: patched), shaded dirt becomes patched, and dark dirt is never colonised.

**Patched grass** (`PatchedGrassBlock`):

- Open: recovers into grass (1 in 48), except on a forest floor outside a clearing.
- Shaded: stays patched.
- Dark: dies back to dirt (1 in 16).
- Spreads onto one nearby non-dark dirt block (1 in 16). Dug or trampled ground regrows, even deep in a forest.

A random tick reaches a given block about once every 68 seconds at the default tick speed. Shade takes about an hour on average to turn grass patched; darkness takes about 20 minutes to turn it patched, then about 20 more to make it dirt.

**Forest floors** ([`ForestFloor.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/block/ForestFloor.java)). Forest biomes are the biome tag `ecology:forest_floor`: `#minecraft:is_forest`, `#minecraft:is_taiga`, `#minecraft:is_jungle` and windswept forest. Datapacks can add modded forests. Ecohaven generates their floors as patched grass (3.6), and the rules above keep them so. A **clearing** has no leaves over the column or over 8 columns 3 blocks away. Leaves are detected by comparing the `MOTION_BLOCKING` and `MOTION_BLOCKING_NO_LEAVES` heightmaps. Columns in unloaded chunks count as covered, so the check never loads chunks.

This produces a cycle: grass in shade becomes patched grass, patched grass in the open recovers into grass (except on forest floors outside clearings), and ground left in darkness ends as dirt.

The custom block is registered with a block item and added to the Building Blocks creative tab.

The client entrypoint gives it biome-based grass colouring, so it should blend into the surrounding environment instead of having one fixed green colour.

### **2.13 Animal movement goals and mixins**

The mixins are what connect the systems above to Minecraft's existing AI.

The main animal-specific goal changes are:

|Animal|Main additions|
|---|---|
|Sheep|Food-seeking, forage exploration, fleeing, water-seeking, water exploration, attraction, shelter-seeking, herd cohesion|
|Chicken|Shared goals, fleeing, shelter-seeking, food-seeking, herd cohesion, forage exploration|
|Cow|Shared goals, fleeing, shelter-seeking, food-seeking, herd cohesion, forage exploration|
|Pig|Shared goals, fleeing, shelter-seeking, food-seeking, herd cohesion, forage exploration|
|Wolf|Shared goals, fleeing, hunger-driven hunting, herd cohesion|
|Horse|Shared goals, food-seeking, forage exploration, shelter-seeking, herd cohesion|

`AnimalEcologyGoals.addSharedGoals()` installs water-seeking (`SeekWaterGoal`), water exploration (`WaterExplorationGoal`) and, when the species has an `AttractionProfiles` entry, an `AttractionGoal`. Sheep add the same goals directly and call `addAttractionGoal()`. Only sheep currently have an attraction profile.

The `SheepMixin` also removes vanilla's `EatBlockGoal` and replaces it with the Ecology food system.

The main integration mixins include:

- `SheepMixin`
    
- `ChickenMixin`
    
- `CowMixin`
    
- `PigMixin`
    
- `WolfMixin`
    
- `AbstractHorseMixin`
    
- `AnimalMixin`
    
- `AnimalBreedingMixin`
    
- `LivingEntityMixin`
    
- `EntityMixin`
    
- `TamableAnimalMixin`
    
- `TemptGoalMixin`
    
- `SpreadingSnowyBlockMixin`
    
- `AnimalActionEntityMixin`
    

There are also accessor mixins such as `MobAccessor`, `SheepAccessor` and `NearestAttackableTargetGoalAccessor`. These allow Ecology to inspect or modify vanilla AI fields that are otherwise inaccessible.

### **2.14 Eating and drinking action state**

Relevant files:

- [`AnimalActionManager.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/animation/AnimalActionManager.java)
    
- [`AnimalActionEvents.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/animation/AnimalActionEvents.java)
    
- [`AnimalActionEntityMixin.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/mixin/AnimalActionEntityMixin.java)
    

The action system defines custom entity events for:

- Starting eating.
    
- Stopping eating.
    
- Starting drinking.
    
- Stopping drinking.
    

`AnimalActionManager` broadcasts these events from the server. `AnimalActionEntityMixin` receives them on the client and maintains an action state and progress value.

The progress increases or decreases gradually, rather than switching instantly.

This provides a shared way for the animal systems to communicate what an animal is doing. The sheep also uses its vanilla eating event/animation path.

### **2.15 Animal spawning**

Relevant file: [`AnimalSpawning.java`](https://github.com/ivaninnocent3-droid/Ecology/blob/main/src/main/java/com/innspectre/ecology/spawn/AnimalSpawning.java).

Ecology modifies the spawn group sizes of existing vanilla animals.

|Animal|Minimum group|Maximum group|
|---|---|---|
|Sheep|6|12|
|Cow|6|12|
|Pig|3|6|
|Chicken|6|8|
|Wolf|2|6|
|Donkey|2|5|
|Llama|4|8|

Mules, which vanilla never spawns naturally, get a spawn entry (weight 1, groups of 1–3) in every biome where donkeys spawn (`addCompanionSpawn`), so mule herds can form.

Apart from mules, it does not add new spawn entries.

Instead, it:

1. Finds the existing spawn entries for the animal.
    
2. Adds together their original weights.
    
3. Removes the old entries.
    
4. Adds a replacement with the original total weight and new group-size range.
    

If an animal does not already naturally spawn in a biome, the code leaves it alone.

### **2.16 Commands and debugging**

The current commands provide ways to inspect and test the systems.

|Command|Purpose|
|---|---|
|`/need`|Read or set the needs of the nearest wolf|
|`/recognition`|Read or change recognition and relationships with the targeted living entity|
|`/herd form`|Form a herd around the nearest suitable mob|
|`/herd info`|Inspect the nearest mob's herd|
|`/herd list`|List herds in the current dimension|
|`/herd clear`|Dissolve herds in the current dimension|
|`/herd debug`|Toggle herd debug highlighting|

`HerdDebugCommand` displays particles above loaded members of the nearest sheep herd.

These are development tools rather than a polished player-facing interface. All of them require permission level 2 (gamemaster), like vanilla cheat commands.

## **3. Ecohaven — trees, woodland surfaces, ground objects and vegetation**

The main entrypoint is [`Ecohaven.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/Ecohaven.java).

Its main initialisation process registers:

- `WoodlandSurfaceFeature`
    
- `VegetationFeature`
    
- `VegetationGrowth`
    
- `GroundFeature`
    
- `GroundObjectFeature`
    
- `GroundMaterialProcessor` (a custom structure processor type)
    

It then uses Fabric's `BiomeModifications` API to attach Ecohaven's placed features to vanilla biomes (see 3.1).

Starting the game with `-Decohaven.debugBiomeFeatures=true` registers a `SERVER_STARTED` listener that logs every biome's generation features. This is a worldgen debugging aid and is off by default.

### **3.1 Biome modification architecture**

Ecohaven does not currently replace vanilla biome definitions.

Instead, it modifies the generation settings of selected existing biomes. There are four groups of modifications:

|Modification|Phase|Biomes|What it does|
|---|---|---|---|
|`tree_profile/<id>`|`REPLACEMENTS`|Each biome with a tree profile|Removes the vanilla tree placed feature and adds Ecohaven trees|
|`decoration/<biome>`|`POST_PROCESSING`|Tree-profile biomes, dark forest, old-growth birch forest, every vegetation-profile biome and every ground-detail biome|Adds, in order: the woodland surface (wooded biomes), the ground objects (3.14), the ground details (3.15), the vegetation feature, and reduced leaf litter (forest and dappled forest)|
|`ground_objects/overworld`|`POST_PROCESSING`|Every other overworld biome|Adds the woodland surface, ground objects, ground details and vegetation, in the same order|

The woodland surface, ground details and vegetation are attached to every overworld biome. They look up the profile per column and do nothing where a biome has none. A datapack profile for any biome, including a modded one, therefore takes effect in new chunks without code changes.

Everything except the trees runs in `POST_PROCESSING`, so it is appended after the trees: Ecohaven's are added during `REPLACEMENTS`, and vanilla trees are already in the list. The woodland surface, ground details and vegetation all measure the canopy above the ground, so the trees must already be placed. Running after the trees also stops tree templates overwriting logs and rocks.

Within one biome the order is fixed, because one modification adds every step:

1. Woodland surface: covered grass becomes patched grass or dirt.
2. Ground objects: placed on grass, patched grass or other natural ground.
3. Ground details: moss, mushrooms, soil, mud, clay, orchids, moss clearings and thickets, also on patched grass.
4. Vegetation: fills the free ground that is left.
5. Reduced leaf litter.

Vegetation is keyed on `BiomeVegetationProfiles` rather than on tree profiles. Biomes that keep their vanilla trees, such as dark forest and old-growth birch forest, still receive Ecohaven vegetation and the woodland surface.

**Datapack profiles.** Ecohaven's runtime profiles use its own copy of Ecology's `ProfileTable` (2.11a), `ecohaven/data/ProfileTable.java`, so it doesn't need Ecology's classes. Keep the two copies in step. They're registered by `EcohavenData`, and the Java tables are the defaults:

|Directory (under `data/<namespace>/`)|Key|Fields|
|---|---|---|
|`ecohaven/vegetation_profiles`|`biome`|`species` (ids such as `"poppy"`, `"short_grass"`), `attempts_per_chunk`, `dominant_patch_chance`, `small_plant_chance`, optional `patched_grass_flower_chance`|
|`ecohaven/ground_detail_profiles`|`biome`|`attempts_per_chunk`, optional `moss`, `mushroom`, `soil`, `mud`, `clay`, `orchid`, `moss_clearing`, `thicket` weights|
|`ecohaven/rock_profiles`|`biome` (or `ecohaven:default`)|`stone_sets` (name → weight), `humidity`|
|`ecohaven/stone_sets`|`id`|`materials` (stone → weight)|
|`ecohaven/ground_wood_palettes`|`biome`|`woods` (wood → weight)|

Rock profiles may name sets that come from a datapack. Unknown set names are skipped, and a rock with no valid set isn't placed. The feature loops' attempt bounds are recomputed after each reload. Tree profiles are not in this list: trees are baked into the generated worldgen JSON at datagen, and those files can be overridden by a datapack directly. Changes affect newly generated chunks only.

This is a useful compatibility-oriented design because it changes selected generation features rather than replacing entire biome files.

It also means Ecohaven can operate on vanilla terrain: the system is decorating terrain that Minecraft has already generated.

### **3.2 Tree profiles and distribution**

Relevant file: [`EcohavenTreeProfiles.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenTreeProfiles.java).

The tree system is driven by profiles rather than hardcoding every tree placement separately.

It has three main concepts:

**BiomeProfile**

Describes a biome and contains:

- Its ID.
    
- Its biome key.
    
- The vanilla tree features to remove.
    
- The Ecohaven tree spawns to add.
    

**TreeSpawn**

Describes a particular type of tree generation, including:

- A spawn ID.
    
- One or more weighted tree families.
    
- `baseCount`: the normal number of placement attempts per chunk.
    
- `extraChance` and `extraCount`: the chance of getting `extraCount` additional attempts. This mirrors vanilla's `countExtra` placement.
    
- A ground-check block (a sapling), used for the survival predicate.
    
- `TreeSizeWeights`: how strongly each size bucket is favoured.
    

Two factory methods build spawns: `TreeSpawn.constant(...)` gives a fixed count, and `TreeSpawn.extra(...)` gives a count with a random bonus. For example, `extra(0, 0.05F, 1)` means no trees normally and one tree in 5% of chunks. This is how sparse biomes such as plains and meadows get occasional lone trees.

The constructor validates the configuration: counts cannot be negative, `extraChance` must be between 0 and 1, and at least one family is required.

**FamilySpawn**

Describes a tree family and its weighting.

It can assign weights to individual variants. If no variant weights are provided, every discovered variant gets a default weight of one.

**Tree sizes**

`TreeSize` defines five buckets: `SMALL`, `NORMAL`, `LARGE`, `GIANT` and `MEGA`. `TreeSizeWeights` assigns each bucket a weight. The default is 3 / 12 / 2 / 1 / 1. A bucket with no templates simply contributes nothing.

**Profile helpers**

- `biomeProfile(...)`: general builder that accepts any list of weighted families.
    
- `oakProfile(...)`: oak-only convenience builder (ground check: oak sapling).
    
- `spruceProfile(...)`: spruce-only convenience builder (ground check: spruce sapling).
    

Each helper has an overload that takes custom `TreeSizeWeights`.

**Current biome assignments**

|Family|Biomes|
|---|---|
|Oak|Plains, sunflower plains, swamp, wooded badlands (matching vanilla)|
|Oak 3 : birch 1|Forest, dappled forest (dappled forest's vanilla poplars have no templates yet)|
|Oak 4 : birch 1|Flower forest|
|Oak 1 : birch 1|Meadow|
|Birch|Birch forest (`birchProfile()`)|
|Spruce|Taiga, snowy taiga, old-growth pine taiga, old-growth spruce taiga, grove, snowy plains, ice spikes|
|Spruce 2 : oak 1|Windswept forest, windswept hills, windswept gravelly hills|
|Oak (placeholder)|Cherry grove, jungle, sparse jungle, savanna, savanna plateau, windswept savanna, mangrove swamp|

The mixes follow vanilla's own tree selectors (for example, vanilla windswept hills are about two-thirds spruce).

**Current limitation:** cherry, jungle, acacia and mangrove biomes still use oak as a stand-in, because there are no templates for those families yet. Dark forest and old-growth birch forest keep their vanilla trees. Grove trees may stand on snow (3.5).

### **3.3 Tree template discovery**

Relevant file: [`EcohavenTreeTemplateCatalog.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenTreeTemplateCatalog.java).

Instead of defining every tree shape directly in Java, Ecohaven uses NBT structure templates.

Templates live in `src/main/resources/data/ecohaven/structure/trees/`. The expected filename format is:

```
<family>[_small|_large|_giant|_mega]_<number>.nbt
```

A template with no size token is a `NORMAL` tree. For example:

```
oak_01.nbt
oak_small_02.nbt
oak_large_01.nbt
birch_small_03.nbt
spruce_02.nbt
```

The templates currently in the repository are:

|Family|Normal|Small|Large|Giant/mega|
|---|---|---|---|---|
|Oak|4|5|0|0|
|Birch|0|2|0|0|
|Spruce|0|4|0|0|

The oak normals are the former large designs, and the oak smalls are the former normal designs.

During data generation, `EcohavenTreeTemplateCatalog`:

1. Locates the tree resource directory.
    
2. Scans its NBT files.
    
3. Extracts the family, size and variant number from each filename.
    
4. Groups templates by family.
    
5. Sorts variants numerically.
    
6. Returns the discovered catalogue.
    

It also checks for invalid filenames and missing tree families.

A useful performance decision is documented in the class: filesystem scanning happens during data generation, not during normal gameplay. The generated world-generation data is what Minecraft uses at runtime.

### **3.4 Configured tree features**

Relevant file: [`EcohavenWorldFeatures.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenWorldFeatures.java).

For each `TreeSpawn`, the datagen process creates a `TemplateFeature`.

It takes the discovered tree templates and builds a weighted template list. Each template's weight is:

```
(family weight ÷ family total) × size weight × variant weight
```

A family's total is the sum of size × variant weights across its templates. Dividing by it makes the family weight a true share: `oak 3 : birch 1` gives 75% oak however many templates each family has. The weights are then scaled to integers and reduced by their common divisor.

Templates whose size weight is zero are skipped. Datagen fails with a clear error if a configured family has no templates, if a configured variant weight names a template that doesn't exist, or if a spawn ends up with no usable templates.

It also uses Minecraft's `BlockIgnoreProcessor.STRUCTURE_AND_AIR` processor list.

The result is that the selected tree template is chosen from the available variants using the configured weights, rather than always using one fixed tree shape.

The feature is registered under a generated Ecohaven feature key.

### **3.5 Placed tree features**

Relevant file: [`EcohavenWorldPlacedFeatures.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenWorldPlacedFeatures.java).

A configured feature describes what should generate. A placed feature describes where and how often it should generate.

Ecohaven's tree placed features use:

- A count: `CountPlacement.of(baseCount)` for constant spawns, or vanilla's `countExtra(baseCount, extraChance, extraCount)` otherwise.
    
- Random placement within the chunk (`InSquarePlacement.spread()`).
    
- An ocean-floor heightmap.
    
- A biome filter.
    
- A block predicate requiring **both** that the origin is air (`ONLY_IN_AIR_PREDICATE`) and that the ground-check sapling would survive there.
    

The air check stops trees from generating underwater, while still allowing trees on banks beside water.

Profiles listed in `EcohavenTreeProfiles.SNOW_GROUND_PROFILES` (currently only grove) copy vanilla's `spruce_on_snow`. An environment scan first climbs up to 8 blocks out of powder snow. The ground check then also accepts a snow block or powder snow below the origin. Without this, the sapling check rejected most grove placements, because the grove surface is mostly snow when trees generate.

**Wide bases.** Tree templates also run `TreeBaseProcessor`, after the air-ignore processor. Every log in the template's bottom layer must stand on solid ground (a sturdy top face that isn't leaves). A base log over a dip is extended straight down, as an upright log of the same wood, by at most 2 blocks through air, plants or snow layers. If any base log would need more, or would hang over water, leaves or another obstacle, the whole tree is skipped. Wide-based trees therefore sit flush with the ground, and only generate where it suits them.

This separates the tree shape from its placement rules, which makes it easier to tune the same family of trees differently in different biomes.

### **3.6 Woodland surface generation**

Relevant file: [`WoodlandSurfaceFeature.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/WoodlandSurfaceFeature.java).

This is one of the ways the two mods interact directly.

Ecohaven looks up:

```
Identifier.fromNamespaceAndPath("ecology", "patched_grass");
```

It expects Ecology to have registered the custom block.

The feature is added to every overworld biome and processes the 16 × 16 columns of the chunk. It has no origin biome filter. Each column checks its own biome. Forest-floor biomes are those in the `ecology:forest_floor` tag (2.12). Woodland biomes are those in `Ecohaven.isWoodland`: tree-profile biomes plus dark forest and old-growth birch forest, which covers wooded plains, meadow, swamp and so on. Any other column is skipped, and a chunk with no wooded columns stops before scanning cover. A chunk straddling a forest edge therefore converts exactly its wooded columns. Checking only one random origin per chunk left straight, chunk-aligned lines along forest edges.

For each column:

1. It finds the ground surface using the ocean-floor heightmap.
    
2. Checks whether the ground is grass or dirt, and whether the column's biome is woodland.
    
3. Scans up to 16 blocks above it for overhead cover.
    
4. Counts leaves, logs and fully light-blocking blocks as cover.
    
5. Chooses a ground replacement.
    

The replacement rules are:

|Biome|Conditions|Result|
|---|---|---|
|Forest floor|Not in a clearing|90% patched grass, 10% dirt|
|Forest floor|Clearing: no covered column within 3 blocks|Ordinary grass|
|Other woodland|Under overhead cover|90% patched grass, 10% dirt|
|Other woodland|No overhead cover|Ordinary grass (uncovered dirt is also turned into grass)|

The clearing test only looks at this chunk's columns. Neighbouring chunks may not have their trees yet, and guessing either way would draw straight lines along chunk borders. Canopy that later overhangs from a neighbour is turned patched at runtime by Ecology (2.12).

Forests therefore have no ordinary grass except in clearings, while wooded plains and meadows only get patched grass under their trees.

Vegetation can grow on patched grass. Grasses and ferns grow there at the normal rate, while flowers are thinned by each biome's `patchedGrassFlowerChance` (see 3.9).

It also connects woodland ground generation to Ecology's grass recovery system. Patched grass outside forests can recover into ordinary grass, while forest floors stay patched except in clearings.

If Ecology's block is missing, the feature logs an error and does not attempt to place it.

### **3.7 Natural vegetation species**

The active vegetation system is in:

```
ecohaven/ecology/vegetation/
```

The core files are:

- `PlantSpecies.java`
    
- `PlantSpeciesRegistry.java`
    
- `PlantRole.java`
    
- `PlantGrowthForm.java`
    
- `VegetationProfile.java`
    
- `BiomeVegetationProfiles.java`
    
- `VegetationPatch.java`
    
- `VegetationFeature.java`
    
- `VegetationGrowth.java`
    

The system uses existing vanilla plant blocks. It does not add a separate custom block for every plant species.

**PlantSpecies**

A species contains:

|Property|Meaning|
|---|---|
|ID|Internal species name|
|Block|The vanilla block it places|
|Role|Its ecological role|
|Growth form|Single-block or double-block|
|Weight|Its base selection weight|
|Shade tolerance|Preferred shade value|
|Moisture preference|Preferred moisture value|
|Exposure preference|Preferred exposure value|
|Spread chance|Chance of spreading from an existing plant|
|Niche|`PlantNiche`: slope tolerance, altitude tolerance, warmth preference, forest-edge affinity, shelter affinity, ground-type factors, lushness affinity|

The constructor validates the numerical values, requiring the preferences and spread chance to be finite values between zero and one. It also checks that the growth form is `DOUBLE_BLOCK` exactly when the block is a vanilla double plant. That check caught tall grass, which was registered as single-block and so generated as a lone lower half.

**Niche** (`PlantNiche`, validated record):

|Field|Range|Effect|
|---|---|---|
|`slopeTolerance`|0–1|No penalty up to it; fades to 0 halfway from it to 1|
|`altitudeTolerance`|0–1|Same, for altitude|
|`warmthPreference`|0–1|Soft factor 0.4–1 (the biome profile already picks the species list)|
|`edgeAffinity`|−1–1|× (1 + affinity × edge), at least 0.1|
|`shelterAffinity`|−1–1|× (1 + affinity × shelter), at least 0.1|
|`groundAffinity`|0–4 per `GroundType`|× factor for the ground block (missing = 1)|
|`lushAffinity`|−1–1|× (1 + affinity × (2 × lushness − 1)), at least 0.1: positive gains in lush areas, negative in sparse ones; 1 at average lushness|

Presets:

|Preset|Slope|Altitude|Edge|Shelter|Lush|Ground factors (others 1)|
|---|---|---|---|---|---|---|
|`grass(warmth)`|.85|.85|0|0|−.3|dirt .8, coarse .7, podzol .6, moss .6, mud .7|
|`fern(warmth)`|.80|.60|−.2|.6|.2|coarse .6, podzol 1.4, moss 1.3|
|`flower(warmth, altitude)`|.50|given|.2|0|.5|dirt .6, coarse .3, podzol .3, moss .4, mud .3|
|`tallFlower(warmth, edge)`|.30|.35|given|.2|.8|dirt .6, coarse .3, podzol .3, moss .3, mud .3|

Overrides: tall grass lush .6, large fern lush .4 (`withLush`).

**Plant roles**

`PlantRole` distinguishes three ecological groups:

- `GROUND_COVER`: plants that occupy open ground.
    
- `UNDERSTORY`: plants suited to growing beneath trees.
    
- `SPECIAL`: distinctive flora restricted to profiles that include them.
    

**Growth forms**

`PlantGrowthForm` distinguishes:

- `SINGLE_BLOCK`
    
- `DOUBLE_BLOCK`
    

This matters because a sunflower, lilac, rose bush, peony or large fern requires two correctly connected blocks.

### **3.8 Complete plant catalogue**

The current `PlantSpeciesRegistry` defines 16 species.

The values below are the configured values in the order:

`weight / shade tolerance / moisture preference / exposure preference / spread chance`.

|Species|Role|Values|
|---|---|---|
|Short grass|Ground cover|35 / .45 / .45 / .50 / .08|
|Tall grass|Ground cover|20 / .35 / .40 / .50 / .06|
|Dandelion|Ground cover|8 / .30 / .35 / .65 / .025|
|Poppy|Ground cover|7 / .30 / .40 / .65 / .025|
|Oxeye daisy|Ground cover|5 / .35 / .45 / .60 / .02|
|Fern|Understory|18 / .80 / .65 / .30 / .07|
|Large fern|Understory|6 / .90 / .70 / .25 / .035|
|Blue orchid|Special|5 / .65 / .90 / .25 / .015|
|Allium|Special|5 / .30 / .40 / .60 / .015|
|Cornflower|Special|5 / .30 / .40 / .70 / .015|
|Lily of the valley|Special|4 / .55 / .55 / .40 / .012|
|Sunflower|Special|7 / .20 / .40 / .90 / .015|
|Lilac|Special|5 / .40 / .50 / .55 / .012|
|Rose bush|Special|5 / .35 / .45 / .60 / .012|
|Peony|Special|5 / .40 / .50 / .55 / .012|
|Wildflowers|Special|4 / .45 / .50 / .55 / .015|

Tall grass, large fern, sunflower, lilac, rose bush and peony use the double-block growth form. The other species use single-block placement.

Niches (warmth preference first):

|Species|Niche|
|---|---|
|Short grass|`grass(.50)`|
|Tall grass|`grass(.50)`, slope .45, edge .5, shelter .5 (grows up around boulders and logs, and at forest edges)|
|Dandelion|`flower(.50, altitude .75)`|
|Poppy|`flower(.55, .50)`|
|Oxeye daisy|`flower(.45, .55)`|
|Fern|`fern(.35)`|
|Large fern|`fern(.35)`, slope .45|
|Blue orchid|`flower(.75, .20)`, mud 1.5, edge 0|
|Allium|`flower(.55, .45)`|
|Cornflower|`flower(.45, .85)` (the high-ground flower)|
|Lily of the valley|`flower(.40, .40)`, edge .6, shelter .3, podzol 1.0, moss .8|
|Sunflower|`tallFlower(.65, edge −.3)`, shelter 0 (open fields)|
|Lilac|`tallFlower(.50, edge .7)`|
|Rose bush|`tallFlower(.55, edge .8)`|
|Peony|`tallFlower(.50, edge .6)`|
|Wildflowers|`flower(.50, .60)`, edge .4|

Sunflowers appear in sunflower plains. Lilac, rose bush and peony appear in forest and flower forest.

The weights are not direct percentages. They are inputs to the weighted selection calculation, which also accounts for the environment.

### **3.9 Biome vegetation profiles**

Relevant file: [`BiomeVegetationProfiles.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/ecology/vegetation/BiomeVegetationProfiles.java).

A `VegetationProfile` defines:

- The biome it belongs to.
    
- Which plant species may occur.
    
- How many generation attempts to make per chunk.
    
- The chance of creating a dominant patch.
    
- The chance of placing a small plant.
    
- `patchedGrassFlowerChance`: how common flowers are on Ecology's patched grass relative to ordinary grass (0–1, default 0.35). Flower forest uses 0.60 and dark forest 0.20. Patched grass forms under canopy, so this tunes how flowery the shaded forest floor is.
    

The profiles are stored in an immutable map keyed by `ResourceKey<Biome>`. This allows direct lookup rather than scanning the entire profile list every time.

The current profiles and their principal generation settings are:

|Biome|Attempts/chunk|Dominant patch chance|Small plant chance|
|---|---|---|---|
|Forest|14|.12|.30|
|Birch forest|14|.12|.28|
|Flower forest|12|.12|.30|
|Dappled forest|14|.12|.30|
|Windswept forest|12|.08|.25|
|Plains|16|.15|.35|
|Sunflower plains|16|.15|.35|
|Meadow|18|.18|.40|
|Jungle|18|.15|.35|
|Sparse jungle|14|.10|.30|
|Swamp|18|.15|.35|
|Taiga|14|.12|.28|
|Old-growth pine taiga|12|.12|.25|
|Old-growth spruce taiga|12|.12|.25|
|Savanna|16|.10|.32|
|Savanna plateau|14|.08|.30|
|Windswept savanna|12|.06|.25|
|Cherry grove|14|.12|.30|
|Grove|14|.12|.28|
|Wooded badlands|12|.06|.25|
|Old-growth birch forest\*|14|.12|.30|
|Dark forest\*|18|.16|.30|

\* These biomes keep their vanilla trees. Their vegetation is attached independently of tree profiles (see 3.1).

The species lists differ between profiles. For example:

- Forests favour grass, ferns and common flowers, with lily of the valley, lilac, rose bush and peony as special flowers.
    
- Birch and old-growth birch forests include wildflowers and lily of the valley.
    
- Flower forests add allium, lilac, rose bush and peony.
    
- Jungles, swamps, taigas and groves lean on ferns and large ferns.
    
- Plains, sunflower plains and meadows are open-ground mixes. Sunflower plains add sunflowers, and meadows add cornflowers.
    
- Swamps include blue orchids.
    
- Savannas and wooded badlands are limited to grasses and dandelions.
    

This means the same placement algorithm can produce different plant communities depending on the biome.

**Biome borders.** The vegetation feature has no origin biome filter. Every normal attempt uses the profile of the biome it lands in, kept with probability `attemptsPerChunk / max` as for ground details. A flower patch uses the profile at its centre and skips positions in other profiles. Spreading uses the target's profile and only copies sources from the same profile. A chunk on a biome border now follows each biome's own rules up to the actual edge. The patch is also planted around the same centre whose environment chose its palette. Before, `placePatch` rolled a second, unrelated centre.

### **3.10 Environmental plant selection**

Relevant files: [`VegetationFeature.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/ecology/vegetation/VegetationFeature.java), `VegetationEnvironment.java` (the measurements), `PlantSuitability.java` (the scoring), `PlantNiche.java`, `GroundType.java`.

This is the main world-generation vegetation feature.

It does not simply choose a random plant from a list. It estimates the local environment and uses those values to influence the species selection.

Each chunk runs three stages:

1. **Normal vegetation:** `attemptsPerChunk × lushness density` random positions (density 0.5 sparse … 1 average … 1.4 lush, 3.10a).
   - Each needs a `GroundType` block with air above: grass, patched grass, dirt, coarse dirt, podzol, moss block or mud. Mud is new; it is where the ground details' mud patches lie, near water.
   - It must pass the profile's `smallPlantChance` roll.
   - The spot is then measured, and a share of attempts is skipped on steep and high ground: `min(0.8, 0.5 × slope + 0.4 × altitude)`.
   - A species is then drawn.
   - If the chosen species is a flower and the ground is patched grass, it must also pass a `patchedGrassFlowerChance` roll. This check is inside the shared placement method, so it applies equally to single plants, flower patches and spreading.
2. **Flower patch:** with a chance of `dominantPatchChance × 0.5 × (0.3 + 1.4 × lushness)`, one flower cluster is attempted (3.11).
3. **Spreading:** see 3.13.

**The spot** (`VegetationEnvironment`, measured once per spot by a `Probe`)

During worldgen, terrain comes from the frozen `OCEAN_FLOOR_WG` heightmap, so trees and ground objects from earlier features never count as terrain. At runtime it comes from `MOTION_BLOCKING_NO_LEAVES`.

|Value|How it is measured|
|---|---|
|Shade|Up to 12 blocks above: leaves 2 points, logs 1, fully light-blocking blocks 2; ÷ 8, at most 1|
|Relief (−1…1)|(spot height − mean height of the 24 columns around it within 2) ÷ 2. Positive = ridge, negative = hollow|
|Slope|Height range of those 24 columns and the spot ÷ 6, at most 1|
|Altitude|(height − sea level − 24) ÷ 120, clamped 0…1: 0 up to y 87, 1 at y 207|
|Warmth|The level's climate **temperature** noise at the spot (smooth across biome borders), mapped from −0.7…0.8 to 0…1, minus 0.25 × altitude|
|Moisture|Water + 0.30 × (climate humidity − 0.5) + 0.20 × hollow depth + the ground's moisture (mud +.30, moss +.15, podzol +.05, coarse dirt −.10) + 0.05 × shelter; clamped 0…1|
|Water (part of moisture)|For each column within 4 blocks, the first water at the ground's height (×1), 1 below (×.7) or 2 below (×.4), times closeness (1 − distance ÷ 5); total ÷ 5, at most 1. A bank just above a river is wet; one 3 blocks above it is not|
|Exposure|0.5 + 0.4 × relief + 0.3 × altitude, clamped: flat lowland 0.5, ridges and mountains higher, hollows lower|
|Forest edge|8 columns 5 blocks away; a column is covered when leaves lie 2–12 blocks above its terrain. An open spot (shade < .5) scores the covered share × 2; a shaded spot scores the open share × 2; at most 1. Uses block reads, because the leaf heightmaps may be missing in neighbouring chunks during worldgen|
|Shelter (worldgen only)|Columns within 2 blocks with a solid, non-leaf, non-replaceable block 1–2 above the spot and above that column's terrain (fallen logs, rocks, stumps, trunks) ÷ 4, at most 1. 0 at runtime, where the heightmaps include objects|
|Ground|`GroundType` of the block below|
|Lushness|The large-scale lushness field at the column (3.10a)|

Before this change, "exposure" was the share of the 24 columns that were *higher* than the spot. That made hollows the most "exposed" spots and flat ground 0, so open-field species (sunflower, cornflower) were penalised on flat plains. It is now a proper ridge/hollow measure.

**Weighted species selection** (`PlantSuitability`)

The basic preference match is:

\[ \text{match}=\max(0,1-|\text{environment}-\text{preference}|) \]

Suitability = shade match × moisture match × exposure match × role × slope tolerance × altitude tolerance × warmth (0.4–1) × edge factor × shelter factor × ground factor × lushness factor (see the niche table in 3.7).

Weight = base weight × suitability, as a float (no rounding). The species is drawn by weight from the profile's list. A plant with a high base weight can still become unlikely where the spot doesn't suit it.

**Role suitability**

- Ground cover: `1 − 0.25 × shade` (somewhat less suitable as shade increases).
- Understory: `0.35 + 0.65 × shade` (more suitable as shade increases).
- Special flora: a neutral multiplier of 1, with its other preferences still applying.

### **3.10a Large-scale lushness**

Relevant files: `Lushness.java`, plus its uses in `VegetationFeature`, `VegetationEnvironment`, `PlantSuitability` and `GroundFeature`.

Spot measurements make two flat, open, dry spots in one biome identical however far apart they are. `Lushness` adds a smooth 0…1 field over the world that stands in for what a single spot can't show (soil quality, old fires, grazing, groundwater), so a large biome has lush stretches and sparse stretches.

- Two 2D simplex octaves: 750-block base wavelength plus a 300-block detail octave at 0.4 amplitude, contrast 1.0, clamped. Seeded from the world seed (salted), so a world always looks the same. One shared instance, rebuilt when the seed changes.
- Sampled over 40 000 × 40 000 blocks for three seeds: mean 0.50, about 14% of the land at each clamped end, otherwise even; lush stretches (> 0.6) average about 350 blocks along a straight line, so patches are roughly 300–500 blocks across.
- The same strength in every biome (no per-biome setting yet, by choice).

|Effect|Sparse (0)|Average (0.5)|Lush (1)|
|---|---|---|---|
|Vegetation attempts|× 0.5|× 1|× 1.4|
|Flower-patch chance|× 0.3|× 1|× 1.7|
|Species mix|short grass favoured|unchanged|flowers, tall flowers, tall grass favoured (`lushAffinity`)|
|Living ground details (moss, mushroom, orchid, moss clearing, thicket)|× 0.6|× 1|× 1.4|
|Bare soil patches (coarse dirt, podzol, rooted dirt)|× 1.4|× 1|× 0.6|
|Mud and clay|unchanged (water-driven)|||

Runtime spreading (4.2) uses the same field through suitability, so meadows stay meadows. Trees are not affected.

The field is a plain 2D noise and doesn't know about wrapping worlds, so in a finite (Exotic Worlds / Ecoscape) world there can be a soft step at the seam (the climate factor has the same limitation).

Dev-only `/ecohaven lushness` prints the value and plant-density factor at the player.

### **3.11 Flower patches**

The patch system creates loose flower clusters, so that special flowers don't only appear as isolated random placements.

Patch-eligible species are every `SPECIAL` species plus any species whose block is in the vanilla `SMALL_FLOWERS` tag (dandelion, poppy, oxeye daisy). Grasses and ferns never form patches, so even plains and savannas can grow flower patches.

`VegetationPatch` stores:

- A palette of up to three flower species.
    
- A dominant species (always part of the palette).
    
- A patch radius.
    
- A dominance value.
    

The current feature uses:

- Radius: 6–10 blocks.
    
- Placement attempts: 18–32.
    
- Palette size: 1–3 species.
    
- Dominance: 68%.
    
- Minimum flower spacing: a squared distance of 6, so flowers aren't placed directly next to each other.
    

The algorithm evaluates the environment at the patch centre and filters the profile's special flowers to those that suit it. It picks a dominant flower and a small palette from those, then samples positions within the patch's circular radius.

At each position the environment is re-evaluated. 68% of placements try the dominant flower, falling back to the palette if the dominant flower doesn't suit that exact spot. The rest are chosen from the palette by environmental weighting.

If no flower in the biome's profile suits the patch centre, no patch is created.

Patches work the same way on patched grass. Because a patch passes its own species to each placement, a patch that runs from open grass onto the shaded forest floor keeps the same flowers there. They just appear less often, by the biome's `patchedGrassFlowerChance`. A patch can also start on patched grass.

### **3.12 Double-block plant placement**

The vegetation feature handles double-block plants separately.

It:

1. Checks that the species is a `DoublePlantBlock`.
    
2. Checks that the upper position is clear.
    
3. Creates the lower and upper block states.
    
4. Checks that the lower state can survive.
    
5. Places the lower half.
    
6. Checks that the upper half can survive.
    
7. Places the upper half.
    

If the upper half cannot be placed, the lower half is removed again.

This prevents failed placements from leaving half a sunflower, peony or other double plant in the world.

### **3.13 World-generation spreading**

The world-generation feature also contains a spreading stage.

For each chunk, it makes six spreading attempts.

Each attempt:

1. Chooses a target position in the chunk.
    
2. Takes up to eight random samples within eight blocks, looking for an existing plant from this biome's profile.
    
3. Checks that the source plant's biome uses the same vegetation profile.
    
4. Uses that species' configured spread chance.
    
5. Keeps the attempt with probability = the species' suitability at the target spot (3.10), so plants don't spread up steep banks or onto ground they dislike.
    
6. Attempts to place another instance of the same species.
    

This creates small local clusters and extends existing plant communities.

There is an important distinction between this feature and the later gameplay growth system: this world-generation spreading stage is only executed as part of chunk decoration. It does not continuously run after the world has generated.

### **3.14 Ground objects (template-based)**

Relevant files:

- [`EcohavenGroundFeatureProfiles.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenGroundFeatureProfiles.java)
    
- [`EcohavenGroundFeatureCatalog.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenGroundFeatureCatalog.java)
    
- [`EcohavenRockMaterialProfiles.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenRockMaterialProfiles.java)
    
- [`GroundObjectFeature.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/GroundObjectFeature.java)
    
- [`GroundMaterialProcessor.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/GroundMaterialProcessor.java)
    

Ground objects are small NBT structures placed on the surface: fallen logs, stumps, wood piles, rocks, boulders, cairns, ruined walls, animal signs and termite mounds. Like trees, they are authored as templates and discovered during datagen, so new designs need no Java changes.

**Categories and spawn rates**

Each category gets at most one placement attempt when its rarity roll succeeds. The numbers are average chunk intervals, not attempts per chunk.

Each category also has a **material kind**, which decides how its templates are recoloured: `WOOD` (biome wood palette), `STONE` (biome stone set, with moss) or `NONE` (placed exactly as built). It can also have a **biome list**. A category with a list only places in those biomes, and biome template folders can narrow that further.

|Category|Kind|Average chunks between attempts|Biomes|Templates in repository|
|---|---|---|---|---|
|`fallen_logs`|wood|12|all|`wood_01` (oak logs)|
|`stumps`|wood|18|all|`stump_01` (oak log, fence, slabs)|
|`wood_piles`|wood|24|all|`wood_pile_01` (oak logs, fences, slabs)|
|`small_rocks`|stone|6|all|`small_rock_01`, `small_rock_02` (cobblestone, slabs, wall)|
|`large_rocks`|stone|16|all|`large_rock_01`, `large_rock_02` (cobblestone, stairs, slabs, wall)|
|`boulders`|stone|32|all|`boulder_01` (cobblestone, stairs)|
|`cairns`|stone|40|plains, snowy plains, meadow, cherry grove, grove, snowy slopes, windswept biomes, taigas, savanna plateau, windswept savanna, badlands, wooded badlands, stony shore|`cairn_01`–`03` (stacked stones topped with a wall post or slab)|
|`ruined_walls`|stone|56|plains, sunflower plains, meadow, the forests, dark forest, old-growth birch, taiga, windswept hills/forest, savannas, snowy plains|`ruined_wall_01`–`03` (straight, corner and collapsed field walls, with rubble)|
|`animal_bones`|none|40|desert, badlands (all three), savannas, snowy plains|none yet (user-designed)|
|`burrows`|none|24|plains, sunflower plains, meadow, savannas, forests, taigas, snowy plains, desert|none yet (user-designed)|
|`nests`|none|28|forests, dark forest, old-growth birch, taigas, jungles, swamp|none yet (user-designed)|
|`termite_mounds`|none|10|savannas, badlands (all three)|none yet (user-designed)|

**No overlaps.** Before placing, the template's box, plus one block around it and the ground layer below, is checked for blocks that only objects or trees contain: logs, slabs, stairs, walls, fences, buttons, cobblestone, mossy cobblestone and shelf mushrooms. If any are found, the attempt is skipped. Natural terrain, plants and leaves don't count, so rocks can still lean on slopes and sit under canopies.

A category with no templates is a safe no-op. Drop NBTs into its folder and rerun `runDatagen`. The cairn and wall templates use the cobblestone family, so they take the local stone set and moss like rocks do.

Every category is added to every overworld biome, after the trees (3.1). Placement uses a rarity filter, random in-chunk spread, the `MOTION_BLOCKING_NO_LEAVES` heightmap and a biome filter. That heightmap looks through leaves. The live ocean-floor heightmap would put the origin on top of the canopy, now that objects run after the trees, so nothing could spawn under a tree. The origin must be air, and the block below must be natural ground. That means anything in the `minecraft:dirt` tag (grass, dirt, coarse dirt, podzol, mycelium, moss, rooted dirt, mud and Ecology's patched grass), the `minecraft:sand` and `minecraft:terracotta` tags (deserts, beaches, badlands), or stone and its common variants, gravel, snow block, sandstone, red sandstone, basalt or blackstone. Sand was added so desert and badlands objects can spawn, which also lets sandy rocks appear in deserts and rocks appear on beaches.

**Template layout**

Templates live under `src/main/resources/data/ecohaven/structure/ground_features/<category>/`:

```
<category>/<name>_<NN>.nbt                         global template
<category>/biomes/<biome>/<name>_<NN>.nbt          minecraft:<biome> only
<category>/biomes/<namespace>/<biome>/<name>_<NN>.nbt   modded biome only
```

A material can be written into the filename, for example `oak_stump_01`, `small_granite_rock_01` or `boulder_granite_01`. Without one, the template is generic and is recoloured at placement time.

Variant numbers 01–99 are design slots, 100 is reserved and 101+ are additions. Unknown category folders, invalid filenames and duplicate slots fail datagen with a clear error.

**Choosing a template**

`GroundObjectFeature`:

1. Reads the biome at the origin.
    
2. Picks a material from that biome's weighted palette: a wood palette for wood categories, or a rock palette for rock categories.
    
3. Resolves templates by specificity: global generic < global material-specific < biome generic < biome and material-specific. The most specific available set wins.
    
4. Places the chosen template with a random rotation, centred on the origin.
    
5. Applies `GroundMaterialProcessor` to recolour the template (below).
    

A material-specific template keeps its own material. A generic wood template takes the one wood rolled in step 2, so a single log pile never mixes woods. A generic rock template takes the rock's rolled **stone set** (below), and every block picks its own stone from it by weight. A grey boulder can therefore mix cobblestone and andesite, with some mossy cobblestone in humid places.

**Recolouring (`GroundMaterialProcessor`)**

- **Wood.** Any block named `<wood>_<suffix>` or `stripped_<wood>_<suffix>` becomes the same suffix in the target wood. That covers log, wood, planks, slab, stairs, fence, fence gate, trapdoor, door, button, pressure plate and leaves. Crimson and warped stem/hyphae and the bamboo block map to and from log/wood.
- **Stone.** Blocks from a known stone family (cobblestone, mossy cobblestone, stone, granite, andesite, diorite, tuff, cobbled deepslate, blackstone, sandstone, red sandstone, calcite, dripstone, basalt, …) are recoloured. Each must be a full block, slab, stairs or wall, and keeps its shape in the new stone: `cobblestone_stairs` becomes `granite_stairs`, `cobblestone_wall` becomes `tuff_wall`, and so on. Only materials that have the needed shape take part in the roll (calcite has no slab, stone has no wall), so the template's outline is always preserved. If no material in the palette has the shape, the block is kept. The material `deepslate` uses the cobbled deepslate family, and `dripstone` uses the dripstone block. With a moss chance (rocks only), a block whose `mossy_` variant exists turns mossy with that chance.
- Block states (axis, facing, half, waterlogging, wall sides) are copied wherever the target block has the same property.
- A material may carry a namespace (`somemod:marble`) to target a modded block family that follows the same naming.
- Material maps are sorted before rolling. `Map.of` iterates in an order that is random per JVM, which would otherwise make the same seed generate different objects.
    

**Wood palettes**

Wood palettes are derived from each biome's tree-profile families. `GROUND_WOOD_OVERRIDES` then corrects biomes whose trees are still oak placeholders: jungle ground objects use jungle wood, savannas use acacia, cherry grove uses cherry and mangrove swamp uses mangrove. `EXTRA_WOOD_BIOMES` adds palettes for dark forest (oak 1 : dark oak 2) and old-growth birch forest, which have no tree profile. Wood categories place nothing in biomes with no wood palette.

**Rock palettes: stone sets**

`EcohavenRockMaterialProfiles` defines rock stone independently of trees, in two layers:

1. **Stone sets**: named groups of stones that look right together in one rock. Each set has its own material weights.

The sets and biome choices below were picked by the user on 25 December 2026, with an aerial render of each biome from their saves.

|Set|Materials (weight)|Ores (weight)|
|---|---|---|
|`grey`|cobblestone 1, stone 2, andesite 3, tuff 2|coal 3, iron 1, copper 1|
|`red`|granite 3, dripstone block 1|copper 2, iron 2|
|`white`|diorite 3, calcite 2|iron 1, coal 1|
|`dark`|cobbled deepslate 1, blackstone 2, smooth basalt 2|copper 2, iron 1|
|`sandy`|sandstone|iron|
|`red_sandy`|red sandstone|iron 3, copper 1|

Stones with no slab, stairs or wall (calcite, dripstone block, smooth basalt; stone has no wall) only fill full-block positions; shaped positions roll among the set's other stones.

2. **Biome rock profiles**: a weight per stone set, plus a humidity from 0 (arid) to 1 (swamp). Biomes without an entry use the default: grey 3, humidity 0.40. An empty profile means no stone objects at all (rocks, boulders, cairns, ruined walls). Examples:

|Biome|Set weights|Humidity|
|---|---|---|
|Forest, flower forest, plains, meadow, windswept hills, grove, stony peaks, snowy plains, beaches, stony shore|grey only|0.25–0.60|
|Birch forests|grey 3–4, white 2|0.55–0.60|
|Dark forest|grey 5, dark 3|0.85|
|Cherry grove, pale garden, snowy slopes|grey 2–3, dark 2|0.40–0.45|
|Taigas|grey 4, red 2–3, white 1, dark 1|0.55–0.70|
|Snowy taiga|grey 4, dark 2|0.40|
|Windswept forest, savannas|grey 4, red 2|0.10–0.30|
|Desert|sandy only|0|
|Badlands, eroded badlands|red 4, red_sandy 2|0|
|Wooded badlands|grey 5, red 2, red_sandy 2|0.05|
|Jungles, swamps|grey 4, dark 2|0.75–1.00|
|Beach|grey 3, sandy 3|0.40|
|Jagged peaks, frozen peaks, ice spikes|none (no rocks)|—|

Each rock rolls **one** set by the biome weights, so a single rock is always one kind of stone. Every block of it then picks its own material from that set, so a grey boulder is a mix of cobblestone, stone, andesite and tuff.

**Ore traces.** About one natural rock in 30 (small rocks, large rocks, boulders; not cairns or walls) gets one or two exposed full blocks swapped for ore, picked by the set's ore weights. Dark host stones get the deepslate ore. See `RockOres`.

**Wet biomes.** Above humidity 0.50, cobblestone's weight in a generic rock rises, up to triple at humidity 1, so grey rocks go from 1 cobblestone in 8 to about 3 in 10 in swamps and jungles (more mossy cobblestone). Stones without a mossy variant get **moss carpets** instead: each column's top block of the rock (its own stones in any shape except walls, or an ore) gets a carpet with 0.6 × the moss chance below, only where the space above is air. Pale garden uses pale moss carpets. See `RockMoss`.

**Ivy.** Where humidity is above 0.60 (dark forest, jungles, swamps), vines grow on the exposed sides of a rock's full stone blocks. Each side gets one with a chance of wet × (0.12 + 0.18 × water proximity), where wet rises from 0 at humidity 0.60 to 1 at humidity 1, and the vine sometimes hangs one or two blocks further down. Vines only go where there is air and the rock face can hold them. The set's materials also decide which material-specific templates can be chosen.

**Moss**

A stone whose mossy variant exists (`mossy_<block>`: cobblestone and its slab, stairs and wall) turns mossy block by block. In practice that means rocks from the grey set. The chance is:

```
moss chance = min(0.80, humidity × 0.35 + waterProximity × 0.45)
```

`waterProximity` is 1 with water right beside the rock, falling linearly to 0 at 6 blocks. The scan goes outward ring by ring, from one block below to one above the origin, and stops at the first water. It only runs for rocks whose set has a mossy-capable stone. So a dry plains rock is about 14 % mossy cobblestone, a swamp rock away from water about 35 %, and a swamp rock beside water 80 %.

**Log and stump decay.** After a fallen log or stump is placed, `FallenLogDecay` ages it to suit its surroundings. It works only inside the template's own bounding box, plus one block around it.

- Decay = clamp(humidity × 0.55 + shade × 0.30 + water proximity × 0.35) × age.
  - Humidity is the biome's rock-profile humidity.
  - Shade is how many of five columns above the log are under leaves, logs or solid blocks.
  - Water proximity uses the same 6-block scan as rock moss.
  - Age is a random 0.25–1 per object, so fresh and rotten logs mix.
- Exposed log tops get a moss carpet with chance 0.7 × decay. Tops that get no moss can get leaf litter (1–4 segments, random facing) with chance 0.55 × the deciduous share. That share is the fraction of the five columns whose cover is deciduous leaves: anything except spruce, cherry, mangrove and azalea. Poplar leaves count.
- **Shelf mushrooms** (`minecraft:shelf_mushroom`, random age 0–1) grow on log sides with chance 0.30 × decay × (0.4 + 0.6 × shade) per side. On fallen logs they go only on the long sides; stumps can have them on any side. Vanilla's rules apply: never next to water, and never beside another shelf mushroom or on a log that already has one beside it.
- Snow on logs is left to vanilla's freeze pass, which runs after all decoration. Exposed log tops in snowy biomes get a snow layer, except where moss or litter is.
- Free soil cells beside the log get mushrooms (brown 2 : red 1) with chance 0.22 × decay × shade. Mushrooms need shade of at least 0.4, except in mushroom fields, which always have some. A few of these cells get a moss carpet instead (0.10 × decay).
- Snowy biomes cut moss to 40%, mushrooms to 25%, ground moss and shelf mushrooms to 30%. Pale garden uses pale moss. Mushroom fields get 1.5× shelf mushrooms.
- Only air is replaced, so leaf litter, plants, snow and water stay. Very dry, open, fresh logs (decay below 0.05) stay bare.

As rough averages: an open plains log gets moss on about 1 top in 10, a dark forest log on about 1 in 3 plus some mushrooms, and a swamp log by water can be fully covered.

**Footing on slopes.** A template's bottom layer sits at the origin's height, so on a slope its downhill side used to hang over air. Fallen logs, wood piles, ruined walls and animal bones are long, low objects that would float over a dip, so they are placed only on level ground: `ObjectFooting.isLevel` requires every column of the footprint to stand on sturdy ground right under the bottom layer, with room in that layer (`EcohavenGroundFeatureProfiles.FLAT_ONLY`). Every other object is seated after placement by `ObjectFooting.seat`, which takes each column's lowest block in the object's box and builds down to solid ground with a block that suits it: a stone shape's full block (a granite slab gets granite under it), a log continued down (stumps), a wooden slab, stair or fence's planks, any other full block itself, otherwise the ground's own soil (dirt under grass). It fills at most 4 blocks, through air, plants, snow layers and water but never leaves or logs, so objects sit in the ground.

**Rock surroundings.** `RockSurroundings` runs after stone rocks:

- **Boulders** (ring 2) and **large rocks** (ring 1) get a ragged ring of gravel and coarse dirt around their footprint: 45% chance per cell at distance 1, 18% at distance 2. The gravel share is 0.45 + 0.45 × water proximity.
- **Small rocks** get 0–3 pebbles (floor buttons) within 2 blocks: stone buttons, or polished blackstone buttons for the dark set.
- Only grass, dirt, coarse dirt, podzol and patched grass with air above are changed. Sandy sets are skipped.

### **3.15 Ground details**

Relevant files:

- [`GroundFeature.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/GroundFeature.java)
    
- [`GroundFeatureProfiles.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/GroundFeatureProfiles.java)
    

Ground details are single-block touches on the forest floor and in wetlands. They run after the trees, the woodland surface and the ground objects (3.1), so shade reflects the real canopy. Each biome profile sets a number of attempts per chunk and a weight for each detail type. Attempts are biome-aware per column: the feature makes up to the largest attempts-per-chunk of any profile. Each attempt uses the profile of the biome it lands in and is kept with probability `attempts / max`, so every biome keeps its density and borders follow the real biome edge. At each attempt the ground must be grass, patched grass, dirt, coarse dirt, podzol, rooted dirt, moss, mud or mycelium, with air above. A detail type is then chosen by weight, and local shade or moisture checks run only after that choice. Patched grass counts as grass or dirt for moss blocks, soil, mud and clay.

|Detail|What it places|Conditions|
|---|---|---|
|Moss|Moss carpet, or occasionally converts grass/dirt to a moss block|Needs some shade or moisture. Moss blocks need more of either|
|Mushroom|Brown or red mushroom|Needs shade ≥ 0.35 or moisture ≥ 0.30|
|Soil|A ragged patch (radius 1–3) of one of coarse dirt, podzol or rooted dirt, with about 15% of another mixed in|1 in 4 soil rolls makes a patch|
|Mud|A patch (radius 1–2) of mud; only cells that are themselves near water|Water within about two blocks; 1 in 2 rolls|
|Clay|A patch (radius 1–2) of clay, same rules|Water nearby; 1 in 3 rolls, so clay is rarer than mud|
|Orchid|Blue orchid|Must be able to survive|
|Moss clearing|A ragged patch (radius 2–4) of moss blocks, 35% with moss carpet on top|Shade ≥ 0.6 at the centre. Converts soft soil, podzol and coarse dirt within 2 blocks of the centre's height|
|Thicket|3–7 bushes within 2 blocks. Cold biomes (base temperature < 0.4): 65% sweet berry bushes (age 1–3), the rest bushes. Elsewhere: bush 55%, sweet berries 20%, firefly bush 12% (only near water), rose bush 8%, otherwise bush|A forest edge: shade ≤ 0.25 at the centre, and at least 2 of 8 samples 5 blocks away with shade ≥ 0.5|

Large-scale lushness (3.10a) then scales each attempt by detail type: living details (moss, mushroom, orchid, moss clearing, thicket) 0.6–1.4×, soil patches the reverse (1.4–0.6×), mud and clay unchanged. The loop makes 1.4 × the maximum attempts, and the detail is chosen before the keep roll so its factor can apply; at average lushness every biome keeps its configured density.

Profiles exist for forest, birch forest, flower forest, dappled forest, windswept forest, dark forest, old-growth birch forest, taiga, snowy taiga, both old-growth taigas, jungle, sparse jungle, swamp and mangrove swamp. The taiga profiles are new: small amounts of moss, mushrooms and soil, with thickets weighted highest. Clearings are weighted most in dark forest; thickets in flower forest and the taigas. Attempts were raised so the older details keep their density. Orchids only appear in jungles. Mud and clay are weighted most heavily in swamps and jungles.

There is deliberately no stone detail. The loose stone slabs and mossy cobblestone it used to scatter were removed, so all stones now come from the ground-object NBT templates. Attempts per chunk were scaled down by the stone detail's old share of the weights, so the other details keep the same rate per chunk.

### **3.15a Coastal zonation**

Relevant files: [`coast/CoastalExposure.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/coast/CoastalExposure.java), [`coast/CoastalTreeFilter.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/coast/CoastalTreeFilter.java) and [`coast/CoastalScrubFeature.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/coast/CoastalScrubFeature.java).

On real exposed coasts, salt spray and wind keep trees back from the sea. The first strip, about 10–30 m deep, is scrub, heath, bracken and grass. Behind it, trees come back small and wind-cut, and they reach full size further inland. Estuaries and sheltered inlets keep trees right down to the water. Ecohaven copies this on any terrain, using only the biome source.

**Exposure.** `CoastalExposure` classifies biomes at sea level as ocean (`#minecraft:is_ocean`), shore (`#minecraft:is_beach`, stony shore, or `#c:is_stony_shores`, which includes Ecoscape's rock pools) or land. Two measures follow from this:

- **Openness** is the share of 16 rays, from the corners of a 16-block grid, that meet ocean within 96 blocks. It is interpolated between the corners. A straight open coast scores about 0.5 at the shoreline, while an estuary or a narrow inlet scores little. The exposure is `smoothstep(0.10, 0.40, openness)`.
- **Distance** to the nearest ocean or shore biome is measured along 12 rays in 4-block steps, up to 64 blocks. It is only measured where the exposure is above zero. The band edges wander by up to ±5 blocks (8-block value noise), so they don't trace the biome border.

The treeless **scrub band** is 24 × exposure blocks wide. Behind it, the **transition band** is 26 × exposure blocks wide. Biome lookups are memoised per thread, in direct-mapped tables keyed by biome cell and grid cell and rebuilt when the world's `RandomState` changes. An inland chunk costs four cached openness lookups.

**Trees.** Every tree spawn now has two placed features with the same count, and both end with the placement modifier `ecohaven:coastal_tree`:

- The normal one (`tree_placements/<id>`) keeps a spot with probability `treeFactor`. This is 0 in the scrub band, rises linearly through the transition band, and is 1 elsewhere. Inland it uses no randomness, so inland trees are unchanged.
- The stunted one (`tree_placements/<id>_coastal`, feature `tree_features/<id>_coastal`) uses the spawn's small templates only, every small template weighted 1 within its family's share. It keeps a spot with probability `(1 − treeFactor) × 0.45`, only inside the transition band.

Together they give small trees near the scrub, normal trees further in, and fewer trees overall. A spawn whose families have no small templates reuses its full mix for the stunted feature. The filter runs last, so only spots that would grow a tree pay for the check. Biomes that keep vanilla trees (dark forest, old-growth birch forest) are not thinned.

**Scrub.** `CoastalScrubFeature` runs after the ground objects and before the ground details and vegetation, so it claims the ground first. It makes 14 attempts per chunk, each kept with probability `scrubFactor × 0.85`. `scrubFactor` is 1 in the scrub band and `(1 − treeFactor) × 0.6` in the transition band. An attempt needs soil (`#minecraft:substrate_overworld`, not sand) with air above, and places a clump within 2 blocks:

|Clump|Contents|Temperate|Cold (< 0.3)|Dry (no rain or > 1.0)|
|---|---|---|---|---|
|Shrub|1–2 persistent leaf blocks over the centre, plus 1–4 at ground level, with grass and ferns at the foot. Oak 80% / birch 20%; spruce when cold; acacia when dry|28|25|20|
|Bush|Bush, some short grass|20|15|30|
|Bracken|Large fern 45%, fern 45%, bush|24|15|–|
|Bramble|Sweet berry bush (age 1–3) 75%, bush|12|25|–|
|Grass|Tall grass 55%, short grass|16|20|15|
|Dry grass|Tall dry grass 40%, short dry grass 45%, dead bush|–|–|35|

Beaches and dunes are left to the terrain mod (for example Ecoscape's dune grass). The scrub stops at sand.

## **4. Ecohaven's gameplay vegetation growth**

Relevant file: [`VegetationGrowth.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/ecology/vegetation/VegetationGrowth.java).

This is the runtime system that makes vegetation continue changing after world generation.

It is registered with:

```
ServerTickEvents.END_LEVEL_TICK.register(
        VegetationGrowth::tick
);
```

It runs every 100 ticks, or approximately every five seconds of game time.

For each player in the level, it performs two attempts around the player's position.

The search radius is eight blocks.

**Runtime growth cycle**

**Every 100 ticks**

The server processes each player in the level.

**Attempt 1**

Try to grow short grass on suitable grass blocks.

**Attempt 2**

Try to spread a nearby established plant.

**Check the biome and environment**

The selected plant must be allowed in the biome and must be able to survive at the destination.

### **4.1 Natural short-grass growth**

The first attempt calls `tryGrowShortGrass()`.

It checks:

- The surface block is ordinary grass.
    
- The position above it is air.
    
- The biome has a vegetation profile.
    
- That profile includes short grass.
    
- Local brightness is at least nine.
    
- Estimated shade is no greater than 0.55.
    
- The random growth chance succeeds.
    

The configured chance is 1% per attempt.

If all checks pass, it places vanilla short grass, provided the block can survive at that position.

This is separate from normal world-generation vegetation placement. It is intended to let short grass gradually establish itself during gameplay.

### **4.2 Existing plants spreading during gameplay**

The second attempt calls `trySpreadPlant()`.

It searches around the target for an existing plant belonging to the same biome profile.

It then checks that species' spread chance.

Unlike world generation, the runtime system has an additional destination rule: it can place plants into either air or vanilla leaf litter.

The code handles two possible leaf-litter positions:

- Leaf litter is the surface block.
    
- Leaf litter is immediately above the heightmap surface.
    

It also requires a local brightness of at least 4 at the destination, a `GroundType` block below it, and a roll against the species' suitability there (3.10, without shelter). Flowers spreading onto patched grass must pass the same `patchedGrassFlowerChance` roll as at world generation.

The plant is not placed until its survival check succeeds.

**Double-block plants receive special handling.** If the lower half is placed but the upper half cannot be placed, the code restores the previous block state. If that previous state was leaf litter, the litter is restored.

This matters because existing leaf litter should remain intact unless a plant can successfully establish itself.

### **4.3 The leaf-litter design**

The intended behaviour has three distinct parts:

1. Reduce vanilla leaf litter generation during world generation.
    
2. Do not make the world-generation vegetation feature replace leaf litter just to increase the number of plants.
    
3. Allow established plants to spread into existing leaf litter after the world has generated.
    

The current architecture follows that separation.

The runtime growth system is responsible for replacing leaf litter. The world-generation vegetation feature is not intended to seek out leaf litter and replace it.

There are no custom leaf-litter blocks.

### **4.4 Reduced vanilla leaf litter generation**

Relevant file: [`EcohavenWorldPlacedFeatures.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenWorldPlacedFeatures.java).

Ecohaven reuses the vanilla `minecraft:leaf_litter` feature.

It creates a separate placed-feature key:

```
ecohaven:reduced_leaf_litter
```

The placement uses the vanilla feature with its own placement modifiers: a count of 32, random in-chunk spread, the world-surface heightmap, a biome filter, a triangular offset (`OffsetPlacement.ofTriangle(7, 3)`), and a predicate requiring air at the position, with a grass block or anything in `minecraft:dirt` below. The dirt tag matters because litter runs after the woodland surface, so the floor under the canopy is usually patched grass.

In vanilla, forest leaf litter comes bundled with the `trees_birch_and_oak_leaf_litter` tree feature, and dappled forest litter with the poplars in `trees_dappled_forest`. Removing those features to make way for Ecohaven's trees also removes the original litter, so `Ecohaven.java` adds the reduced placement back to exactly those two profiles (`REDUCED_LEAF_LITTER_PROFILES`).

This is a placement adjustment, not a replacement block or a custom litter implementation.

Dark forest keeps its vanilla trees and its own `patch_leaf_litter` feature, so its litter is unchanged.

## **5. How the two mods interact**

Here is a practical example of the intended combined ecosystem.

**A forest generates**

Ecohaven

- Custom tree templates are placed.
    
- Woodland surface generation adjusts covered ground.
    
- Biome-specific vegetation is selected.
    
- Fallen logs, stumps, rocks and boulders are scattered, using the biome's wood and rock materials.
    
- Moss, mushrooms, stones and soil patches are added to the forest floor.
    
- Vanilla leaf litter is generated less frequently in the forest and dappled forest profiles.
    

**An animal lives in the forest**

Ecology

- Hunger and thirst are tracked.
    
- The animal finds suitable food and water.
    
- It can join or form a herd.
    
- It can react to threats.
    
- It can search for shelter.
    

**The animal grazes**

Ecology

- Vegetation is consumed.
    
- The animal receives hunger restoration.
    
- The ground can become patched grass or dirt.
    

**The ground recovers**

Ecology and Ecohaven

- Patched grass can recover into ordinary grass.
    
- Grass spreads into shaded dirt as patched grass.
    
- Ecohaven's runtime growth can establish short grass.
    
- Nearby vegetation can spread.
    
- Existing leaf litter can be replaced by a successfully established plant.
    

**The habitat continues changing**

Both mods

- The landscape is not simply a static arrangement of decorative blocks.
    
- Animals and vegetation can affect the appearance of their surroundings.
    

The important design decision is that Ecology does not need to know how Ecohaven generated its trees or vegetation. It operates on the blocks and entities it finds in the world.

Likewise, Ecohaven does not need to implement animal AI. It provides the habitat and vegetation systems, while Ecology handles the animals.

## **6. Build and registration architecture**

Both projects currently target Minecraft 26.3, Java 25, Fabric Loader 0.20.1 and Fabric API.

They use Fabric Loom and Gradle.

### **Ecology**

The Gradle project uses split environment source sets:

```
src/
├── main/
│   ├── java/
│   └── resources/
└── client/
    └── java/
```

The common source set contains the animal systems and mixins. The client source set contains client-only registration such as patched-grass colouring.

Its Fabric metadata registers:

- The main mod entrypoint.
    
- The client entrypoint.
    
- The data-generation entrypoint.
    
- The common mixin configuration.
    
- The client mixin configuration.
    

The Ecology data-generation entrypoint currently has an empty `onInitializeDataGenerator()` method, so it does not yet provide a substantial datagen pipeline.

### **Ecohaven**

Ecohaven uses a dynamic registry data-generation system.

Its main datagen classes are:

- [`EcohavenDataGenerator.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenDataGenerator.java)
    
- [`EcohavenWorldgenProvider.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenWorldgenProvider.java)
    
- [`EcohavenWorldFeatures.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenWorldFeatures.java)
    
- [`EcohavenWorldPlacedFeatures.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenWorldPlacedFeatures.java)
    
- [`EcohavenTreeTemplateCatalog.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenTreeTemplateCatalog.java) and [`EcohavenGroundFeatureCatalog.java`](https://github.com/ivaninnocent3-droid/Ecohaven/blob/main/src/main/java/io/github/ivaninnocent3_droid/ecohaven/EcohavenGroundFeatureCatalog.java) (NBT discovery)
    

The datagen entrypoint builds the feature and placed-feature registries, and the provider writes them into `src/main/generated/data/ecohaven/worldgen/`. The generated JSON is committed to the repository.

The custom `GroundObjectFeature` and `GroundMaterialProcessor` types are registered inside the datagen entrypoint as well, because datagen runs in its own JVM and must be able to serialise them.

This is the system responsible for producing the JSON world-generation definitions used by Minecraft. Any change to a tree profile, ground-object category, placement rule or NBT template requires running `runDatagen` again. Changes only affect newly generated chunks.

Ecohaven also excludes `.cache` files from resource processing. That is important because generated data includes cache information that should not be packaged as normal game resources.

`processResources` expands `${version}` in `fabric.mod.json` from the Gradle project version.

### **Editing structures in-game**

`GalleryCommand` adds `/ecohaven gallery` in development runs only, for operators. In a creative superflat world it lays out every `ecohaven:` structure template in a grid at the player's feet. There is one row per folder (trees, each ground-object category, each biome subfolder), and templates are placed raw: no rotation, recolouring or processors. Each template gets a SAVE-mode structure block one block before its corner, already set to the template's name and size, so a design can be edited in place and re-saved with one click. Each ground-object category row ends with an empty 5×5×5 slot pre-named with the next free variant, for new designs.

Structure blocks save into the world (`run/saves/<world>/generated/ecohaven/structure/`), and in that world those copies take priority over the mod's templates. `gradlew syncStructures -Pworld="<world folder>"` copies them back into `src/main/resources/data/ecohaven/structure/`. Run `runDatagen` afterwards if any template is new.

### **Dependency between the projects**

Ecohaven is **standalone**. Ecology is optional: `fabric.mod.json` lists it under `suggests` (`"ecology": ">=1.0.0"`), not `depends`, and Ecohaven doesn't compile against it.

- **Shared code**: the only class Ecohaven used, `ProfileTable`, is copied into `ecohaven/data/`.
- **Patched grass** is looked up by id (`EcologyBlocks`). Without Ecology the lookup returns `null`:
  - `WoodlandSurfaceFeature` places nothing, so forest floors keep vanilla grass (logged once at startup);
  - every `isPatchedGrass` check is simply false.
- **`ecology:forest_floor`** is Ecology's tag and is only read by the woodland surface, so Ecohaven doesn't ship it.

For testing both together, the dev runs (`runClient`, `runServer`, `runDatagen`) load Ecology at runtime only:

```
if (project.ecology_in_dev.toBoolean()) {
    localRuntime "com.innspectre.ecology:ecology:${ecology_version}"   // gradle.properties: ecology_version=1.0.0, ecology_in_dev=true
}
```

- **Where it comes from**: the local Maven repository (`~/.m2`); run `gradlew publishToMavenLocal` in `../Ecology` after changing it. `mavenLocal()` is restricted to Ecology's group.
- **Testing Ecohaven alone**: pass `-Pecology_in_dev=false`.
- **CI**: builds Ecohaven alone with that flag and checks out nothing else.

If Ecohaven ever needs Ecology's code directly, guard it with `FabricLoader.getInstance().isModLoaded(Ecohaven.ECOLOGY_ID)`, and keep the calls in a class that is only loaded when Ecology is present.

## **7. What is implemented versus what is still planned?**

This is a particularly important distinction because the world-generation planning documents describe a much larger project than the current repositories implement.

### **Implemented in the repositories**

|System|Current status|
|---|---|
|Ecology Fabric mod entrypoint|Implemented|
|Persistent hunger and thirst|Implemented|
|Starvation damage|Implemented|
|Grazing and vegetation consumption|Implemented|
|Natural breeding|Implemented|
|Food-area evaluation and exploration|Implemented|
|Water-seeking and water memory|Implemented|
|Shelter-seeking|Implemented|
|Herd formation and membership|Implemented|
|Herd cohesion|Implemented|
|Herd alarm propagation|Implemented|
|Individual threat detection|Implemented|
|Temperament and recognition|Implemented|
|Wolf and fox predation|Implemented|
|Custom patched grass and recovery|Implemented|
|Animal spawn-group changes|Implemented|
|Ecohaven tree-template generation|Implemented|
|Biome-specific tree profiles|Implemented (oak, birch and spruce families; cherry, jungle, savanna and mangrove biomes still use oak placeholders)|
|Tree size buckets (small/normal/large/giant/mega)|Implemented (no giant or mega templates yet)|
|Underwater-tree prevention|Implemented|
|Woodland surface feature|Implemented|
|Template-based ground objects (logs, stumps, wood piles, rocks, boulders)|Implemented (1–2 templates per category)|
|Biome wood and rock material swapping for ground objects|Implemented|
|Small ground details (moss, mushrooms, soil, mud, clay, orchids, moss clearings, thickets)|Implemented|
|Biome-specific vegetation profiles|Implemented|
|Environmental vegetation selection|Implemented|
|Flower patches|Implemented|
|World-generation vegetation spreading|Implemented|
|Runtime short-grass growth|Implemented|
|Runtime plant spreading|Implemented|
|Reduced vanilla leaf litter placement|Implemented|
|Runtime plant replacement of vanilla leaf litter|Implemented|

### **Planned, but not implemented in the current source**

The plans also describe:

- A deterministic macro-scale map of continents and islands.
    
- Custom continentalness and terrain density functions.
    
- Large, distinct continents with climate bands.
    
- Shallow continental shelves and deeper oceans.
    
- Rivers, lakes and later stream networks.
    
- Guaranteed biome and structure variety per continent.
    
- New biomes registered through Biolith.
    
- A Giant's Causeway-style coastal feature.
    
- Finite toroidal worlds.
    
- Player-specific coordinate views and seam handling.
    
- Exploration progression with locked continents.
    
- A Nether Star shrine.
    
- The Worldseeker Compass.
    
- Gradual frontier currents and wind resistance.
    
- Portal restrictions for locked regions.
    

These are described in the project documents `World mod plan.md` and `World generation.md`, but they are not currently implemented in the two repositories.

There is also an architectural distinction between the two planning documents:

- `World mod plan.md` selects Exotic Worlds as the intended topology dependency and says the project's own toroidal/moving-window layer is dropped for now.
    
- `World generation.md` explores a more extensive player-centred coordinate system and seam-management design.
    

Those are design alternatives to settle before implementing finite-world topology. Neither is currently part of Ecohaven's code.

## **8. Improvements and open issues**

These are not all architectural problems, but they are worth addressing before adding more systems.

**Resolved**

- The recursive `SeekWaterGoal.stopDrinking()` bug is fixed.
    
- Water goals are installed for every supported animal through `AnimalEcologyGoals.addSharedGoals()`, and the attraction system is connected.
    
- Needs are only tracked for animals with a food profile, so unsupported animals never starve.
    
- Horses now seek shelter.
    
- Trees no longer generate underwater.
    
- Birch forest, flower forest, dappled forest, meadow, grove, the windswept biomes, snowy plains and ice spikes use vanilla-matching tree families instead of oak placeholders.
    
- Tree family weights are now true shares, whatever the template count.
    
- Dark forest and old-growth birch forest receive their vegetation and woodland surface.
    
- Sunflowers, lilacs, rose bushes and peonies generate, and common flowers can form patches.
    
- Vegetation now grows on patched grass. Flower density there is configurable per biome, and flower patches carry onto it.
    
- Reduced leaf litter is restored in dappled forest as well as forest.
    
- The legacy vegetation classes, leftover patch artefacts, broken mixin configs and template READMEs and metadata are cleaned up. The debug commands require permission level 2, and the biome feature log is opt-in.
    
- Ground objects and ground details now run after the trees and the woodland surface, so shade is measured under the real canopy and tree templates no longer overwrite logs and rocks.
    
- Ground objects are recoloured by biome again. The chosen material used to be thrown away for generic templates, and cobblestone was mapped to non-existent ids such as `granite_cobblestone`. Stone is now a weighted per-block mix that keeps each block's shape. Wood covers every block in the family.
    
- The stray stone slabs and mossy cobblestone from the ground-detail stone type are removed.
    
- Grove trees can stand on snow.
    
- Ecology's `ShelterManager` walks a tracked-animal set (like `HerdTicker`) instead of every loaded entity, and advances needs once a second instead of every tick. That gives the same totals, because decay is elapsed-time based. `NeedManager.set` keeps the time not yet applied rather than discarding it.
    
- `SurvivalEvents` and `NaturalBreedingManager` walk a shared `NeedTrackedAnimals` set.
    
- Mooshrooms, donkeys, mules and llamas herd. Herds of species without a shelter profile (wolves) no longer go into shelter mode at night.
    
- Rocks use biome-weighted stone sets (grey, red, white, dark, sandy, red sandy), with mossy cobblestone driven by humidity and nearby water, and a trace of ore in about one rock in 30.
    
- The flower-patch palette roll in `VegetationFeature` is bounded.
    
- Ground objects use the no-leaves heightmap, so they spawn under canopies again. Reduced leaf litter lands on patched grass.
    
- No more straight chunk lines at biome borders. The woodland surface, vegetation and ground details check the biome per column or attempt instead of at one origin per chunk. Flower patches are planted around the centre that chose their palette.
    
- Mooshrooms, donkeys, mules and llamas are fully simulated: needs, grazing, water, shelter, wolf prey (not llamas) and spawning (mules now spawn with donkeys). Tamed animals are exempt from needs, shelter, herds and natural breeding.
    
- Natural breeding respects per-species population limits. Wild horses, donkeys and llamas can now breed: vanilla requires them to be tamed for love mode, so they used to never breed naturally.
    
- Profiles for both mods can be overridden by datapacks.
    
- Foxes hunt chickens and rabbits only when hungry, and have needs. Predators never target player-owned animals. `LargePreyProfiles` is renamed `PreyProfiles`.
    
- Patched grass already recovers by itself: it random-ticks and turns back into grass (1 in 48 per tick) when the light above is 9 or more.
    

**1. Remaining goal-coverage gaps**

- Wolves have no shelter-seeking, by design, so they never get the slower sheltered decay.
    
- Only sheep have an attraction profile.
    

**2. Remaining tree placeholders**

Cherry grove, jungle, sparse jungle, the savannas and mangrove swamp still use oak, pending cherry, jungle, acacia and mangrove templates. Dappled forest uses oak and birch in place of poplars. No giant or mega templates exist yet.

**3. Ground-object content**

Each ground-object category has only one or two templates.

**4. Performance of periodic world and entity scans**

The project already contains several good performance decisions:

- HerdTicker tracks loaded herdable animals.
    
- IndividualThreatTicker tracks supported animals.
    
- Forage exploration staggers assessments.
    
- Vegetation generation uses small environmental scans.
    
- Water and forage searches avoid deliberately loading chunks just to inspect them.
    
- Tree and ground-object template filesystem scanning only happens during datagen.
    
- Ground objects use rarity filters (one attempt every 6–32 chunks per category) rather than attempts in every chunk.
    
- Ground details run shade and moisture scans only after a detail type has been chosen.
    
- Grass spread in shade uses eight random samples rather than scanning the full area.
    

A code review on 17 December 2026 (no profiler run yet) found:

- `ShelterManager`: walks only its tracked animals (shelter, herd and need species), and advances needs once a second.
    
- `SurvivalEvents` (every 20 ticks) and `NaturalBreedingManager` (every 200 ticks, one bounding-box query per eligible adult): walk only `NeedTrackedAnimals`.
    
- `WoodlandSurfaceFeature`: at most 256 × 16 = 4,096 block reads per chunk, and covered columns stop at the first leaf or log. That's small next to vanilla ore and carver work.
    
- `VegetationGrowth`: 2 attempts per player every 100 ticks, each with at most 8 heightmap samples. Negligible.
    
- `GroundFeature`, `VegetationFeature` and the ground objects: fixed attempts per chunk with small local scans. Template lookups are cached by the structure manager, and stone/wood id lookups are cached by the processor.
    

No Ecology tick handler walks every loaded entity any more. Profiling with large animal populations and several players is still worthwhile.

**5. Remaining housekeeping**

- Ecology's data-generation entrypoint is still empty. That's harmless, and kept as a placeholder for future datagen.
    

## **9. The architecture to preserve going forward**

The current separation of responsibilities should be kept and built on, rather than merging the systems.

**Ecology — simulation layer**

1. Animal needs and survival
    
2. Food, water and shelter
    
3. Herd organisation
    
4. Recognition and temperament
    
5. Threats, predation and breeding
    

**Ecohaven — environment layer**

1. Terrain and biome generation
    
2. Tree templates and distribution
    
3. Woodland ground surfaces, ground objects and ground details
    
4. Vegetation profiles and placement
    
5. Long-term vegetation growth
    

**Future world architecture**

1. Macro-scale geography
    
2. Continents and climate systems
    
3. Rivers, lakes and hydrology
    
4. Optional finite-world topology
    
5. Optional exploration progression
    

The strongest part of the current design is that both mods are already organised around reusable data and managers rather than one enormous class containing every behaviour.

For example:

- A new animal species can receive a food profile, temperament, herd profile and shelter profile without rewriting the whole simulation.
    
- A new plant species can be added to the plant catalogue and selected by the existing vegetation algorithm.
    
- A new biome can receive a vegetation profile and tree profile without needing a separate generation algorithm.
    
- A new tree, rock or log design is just an NBT file with the right name. Running datagen picks it up with no Java changes.
    
- A new ground-object category is one line in `EcohavenGroundFeatureProfiles` plus a folder.
    
- Future terrain generation can feed into the existing biome and decoration systems rather than replacing them.
    

The next sensible steps are:

1. Author cherry, jungle, acacia, mangrove and poplar tree templates and switch the remaining placeholder biomes.
    
2. Grow the ground-object template library.
    
3. Profile the periodic entity scans with large herds.
    
4. Test Ecohaven both alone and with Ecology.
    

Once those foundations are stable, expanding the species catalogue and moving on to terrain generation will be much safer.

**In short:** Ecology is becoming the living simulation of the world, while Ecohaven is becoming the system that creates and maintains the world those animals inhabit. The continental geography and finite-world ideas are the next major layer, not something already present in the current code.