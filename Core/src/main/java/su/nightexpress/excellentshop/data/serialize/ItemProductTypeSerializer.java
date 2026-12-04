package su.nightexpress.excellentshop.data.serialize;

import java.lang.reflect.Type;

import org.bukkit.inventory.ItemStack;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;

import su.nightexpress.excellentshop.product.content.ItemContent;
import su.nightexpress.nightcore.integration.item.AdaptedItem;
import su.nightexpress.nightcore.integration.item.ItemBridge;
import su.nightexpress.nightcore.integration.item.data.ItemSnbtData;
import su.nightexpress.nightcore.util.ItemTag;

public class ItemProductTypeSerializer implements JsonSerializer<ItemContent>, JsonDeserializer<ItemContent> {

    @Override
    public ItemContent deserialize(JsonElement json, Type typeOfT,
                                   JsonDeserializationContext context) throws JsonParseException {
        JsonObject object = json.getAsJsonObject();

        /* if (object.has("adapter")) {
            String adapterName = object.get("adapter").getAsString();
            ItemProvider adapter = ItemBridge.get().getProvider(adapterName);
            if (!(adapter instanceof BaseIdentifiableItemProvider itemAdapter)) return null;
        
            String itemId = object.get("itemId").getAsString();
            int amount = object.get("amount").getAsInt();
        
            return new ItemContent(new BaseProviderDataItem<ItemIdData>(new ItemIdData(itemId, amount)), true);
        }
        else  */if (object.has("itemTag")) {
            String itemTag = object.get("itemTag").getAsString();
            int dataVersion = object.get("dataVersion").getAsInt();

            ItemTag tag = new ItemTag(itemTag, dataVersion);
            ItemStack itemStack = tag.createOptional().orElse(null);
            if (itemStack == null) return null;

            AdaptedItem adaptedItem = ItemBridge.get().adaptNative(itemStack);

            return new ItemContent(adaptedItem, true);
        }

        return null;
    }

    @Override
    public JsonElement serialize(ItemContent type, Type typeOfSrc, JsonSerializationContext context) {
        JsonObject object = new JsonObject();

        AdaptedItem adaptedItem = type.getAdaptedItem();
        if (adaptedItem.getData() instanceof ItemSnbtData snbtData) {
            object.addProperty("itemTag", snbtData.tag().getTag());
            object.addProperty("dataVersion", snbtData.tag().getDataVersion());
        }
        /* else if (adaptedItem instanceof AdaptedCustomStack customStack) {
            object.addProperty("adapter", customStack.getAdapter().getName());
            object.addProperty("itemId", customStack.getData().getItemId());
            object.addProperty("amount", customStack.getAmount());
        } */

        return object;
    }
}
