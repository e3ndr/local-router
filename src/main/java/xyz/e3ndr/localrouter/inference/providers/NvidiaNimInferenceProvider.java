package xyz.e3ndr.localrouter.inference.providers;

import co.casterlabs.rakurai.json.element.JsonObject;
import xyz.e3ndr.localrouter.inference.InferenceProviderType;

public class NvidiaNimInferenceProvider extends _OAICompatibleInferenceProvider {

    public NvidiaNimInferenceProvider(String id, JsonObject config) {
        super(id, config);
        this.init();
    }

    @Override
    protected String baseUrl() {
        return "https://integrate.api.nvidia.com";
    }

    @Override
    public String v1Prefix() {
        return "/v1";
    }

    @Override
    public InferenceProviderType type() {
        return InferenceProviderType.NVIDIA_NIM;
    }

}
