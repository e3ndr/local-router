import { dev } from '$app/environment';

const ENDPOINT = dev ? 'http://localhost:8081' : ``;

// The list API never returns real API keys - this sentinel stands in for a stored key
// (password-field rendering). PATCHing the sentinel back = keep the current key.
export const API_KEY_SENTINEL = 'SENTINELDONOTUSE';

// ----------------------------------------------------------------

export declare type InferenceProviderType =
	| 'OLLAMA'
	| 'VLLM'
	| 'VLLM_OMNI'
	| 'KOKORO_FASTAPI'
	| 'PARAKEET'
	| 'COMFYUI'
	| 'GENERIC'
	| 'OPENAI'
	| 'DEEPINFRA'
	| 'GROQ'
	| 'TOGETHER_AI'
	| 'FIREWORKS_AI'
	| 'CEREBRAS'
	| 'DEEPSEEK'
	| 'MISTRAL'
	| 'XAI'
	| 'OPENROUTER'
	| 'PERPLEXITY'
	| 'SAMBANOVA'
	| 'NVIDIA_NIM'
	| 'NOVITA'
	| 'QWEN'
	| 'MOONSHOT'
	| 'GOOGLE_GEMINI'
	| 'CHUTES'
	| 'COHERE'
	| 'HUGGINGFACE'
	| 'POOLSIDE'
	| 'BASETEN';

export declare interface InferenceProvider {
	id: string;
	type: InferenceProviderType;
	resourcePool: string;
	healthy: boolean;
	url?: string;
	apiKey?: string;
	concurrency: number;
	concurrencyMatchesModel: boolean;
}

export declare interface InferenceProviderCreateRequest {
	id: string;
	type: InferenceProviderType;
	resourcePool: string;
	url: string;
	apiKey: string;
	concurrency?: number;
	concurrencyMatchesModel?: boolean;
}

export declare type InFlightInferenceStatus = 'WAITING' | 'RUNNING' | 'CANCELLED';

export declare interface InFlightInference {
	id: string;
	providerId: string;
	modelId: string;
	status: InFlightInferenceStatus;
	streaming?: boolean;
	streamStartedAt?: number;
	tokensReceived?: number;
	tokensPerSecond?: number;
}

export function formatBytes(n: number): string {
	if (n < 1024) {
		return n + ' B';
	}
	if (n < 1024 * 1024) {
		return (n / 1024).toFixed(1) + ' KB';
	}
	return (n / (1024 * 1024)).toFixed(1) + ' MB';
}

// Cumulative telemetry for one provider + model + API key since the last reset.
// Request times, latencies and byte totals are sums - averages are derived from
// the sample counts.
export declare interface ProviderMetrics {
	requests: number;
	requests_failed: number;
	stream_requests: number;
	prompt_tokens: number;
	completion_tokens: number;
	total_tokens: number;
	cached_tokens: number;
	audio_prompt_tokens: number;
	audio_completion_tokens: number;
	reasoning_tokens: number;
	accepted_prediction_tokens: number;
	rejected_prediction_tokens: number;
	request_time_ms: number;
	queue_wait_ms: number;
	ttft_ms: number;
	ttfb_ms: number;
	ttft_samples: number;
	ttfb_samples: number;
	bytes_sent: number;
	bytes_recv: number;
	last_used: number;
}

// One provider + API key's metrics: its "_total" row plus one row per model.
export declare interface ProviderMetricsByModel {
	_total: ProviderMetrics;
	[model: string]: ProviderMetrics;
}

// One provider's metrics: one entry per API key, plus a synthetic "_total" key
// aggregating across all of them.
export declare interface ProviderMetricsByKey {
	[keyId: string]: ProviderMetricsByModel;
}

export async function getProviderMetrics(): Promise<Record<string, ProviderMetricsByKey>> {
	const response = await fetch(`${ENDPOINT}/api/providers/metrics`);
	if (!response.ok) {
		throw await response.text();
	}
	return await response.json();
}

export async function getApiKeyMetrics(): Promise<Record<string, ProviderMetrics>> {
	const response = await fetch(`${ENDPOINT}/api/keys/metrics`);
	if (!response.ok) {
		throw await response.text();
	}
	return await response.json();
}

export async function resetProviderMetrics(): Promise<void> {
	const response = await fetch(`${ENDPOINT}/api/providers/metrics/reset`, {
		method: 'POST'
	});
	if (!response.ok) {
		throw await response.text();
	}
}

export async function listProviders(): Promise<InferenceProvider[]> {
	const response = await fetch(`${ENDPOINT}/api/providers`);
	if (!response.ok) {
		throw await response.text();
	}
	return await response.json();
}

export async function getProviderHealth(): Promise<Record<string, boolean>> {
	const response = await fetch(`${ENDPOINT}/api/providers/health`);
	if (!response.ok) {
		throw await response.text();
	}
	return await response.json();
}

export async function getInFlight(): Promise<InFlightInference[]> {
	const response = await fetch(`${ENDPOINT}/api/providers/inflight`);
	if (!response.ok) {
		throw await response.text();
	}
	return await response.json();
}

export async function cancelInFlight(id: string): Promise<void> {
	const response = await fetch(`${ENDPOINT}/api/providers/inflight/${id}`, {
		method: 'DELETE'
	});
	if (!response.ok) {
		throw await response.text();
	}
}

export async function createProvider(req: InferenceProviderCreateRequest): Promise<void> {
	const response = await fetch(`${ENDPOINT}/api/providers`, {
		method: 'POST',
		headers: {
			'Content-Type': 'application/json'
		},
		body: JSON.stringify(req)
	});
	if (!response.ok) {
		throw await response.text();
	}
}

export async function deleteProvider(id: string): Promise<void> {
	const response = await fetch(`${ENDPOINT}/api/providers/${id}`, {
		method: 'DELETE'
	});
	if (!response.ok) {
		throw await response.text();
	}
}

export async function updateProvider(
	id: string,
	req: InferenceProviderCreateRequest
): Promise<void> {
	const response = await fetch(`${ENDPOINT}/api/providers/${id}`, {
		method: 'PATCH',
		headers: {
			'Content-Type': 'application/json'
		},
		body: JSON.stringify(req)
	});
	if (!response.ok) {
		throw await response.text();
	}
}

// ----------------------------------------------------------------

export async function sleepAllProviders(pool?: string): Promise<{
slept: string[];
failed: Record<string, string>;
}> {
	const response = await fetch(`${ENDPOINT}/api/providers/sleep`, {
		method: 'POST',
		headers: {
			'Content-Type': 'application/json'
		},
		body: JSON.stringify(pool ? { pool } : {})
	});
	if (!response.ok) {
		throw await response.text();
	}
	return await response.json();
}

export declare interface ApiKey {
	key: string | null;
	id: string;
	description: string;
}

export async function listApiKeys(): Promise<ApiKey[]> {
	const response = await fetch(`${ENDPOINT}/api/keys`);
	if (!response.ok) {
		throw await response.text();
	}
	return await response.json();
}

export async function createApiKey(description: string): Promise<ApiKey> {
	const response = await fetch(`${ENDPOINT}/api/keys`, {
		method: 'POST',
		headers: {
			'Content-Type': 'application/json'
		},
		body: JSON.stringify({ description })
	});
	if (!response.ok) {
		throw await response.text();
	}
	return await response.json();
}

export async function editApiKey(id: string, description: string): Promise<void> {
	const response = await fetch(`${ENDPOINT}/api/keys/${id}`, {
		method: 'PATCH',
		headers: {
			'Content-Type': 'application/json'
		},
		body: JSON.stringify({ description })
	});
	if (!response.ok) {
		throw await response.text();
	}
}

export async function deleteApiKey(id: string): Promise<void> {
	const response = await fetch(`${ENDPOINT}/api/keys/${id}`, {
		method: 'DELETE'
	});
	if (!response.ok) {
		throw await response.text();
	}
}

// ----------------------------------------------------------------

export declare interface ModelAlias {
	alias: string;
	actual: string;
}

export declare interface Model {
	id: string;
}

export async function listModels(): Promise<Model[]> {
	const response = await fetch(`${ENDPOINT}/api/models`);
	if (!response.ok) {
		throw await response.text();
	}
	return await response.json();
}

export async function listModelAliases(): Promise<ModelAlias[]> {
	const response = await fetch(`${ENDPOINT}/api/models/aliases`);
	if (!response.ok) {
		throw await response.text();
	}
	return await response.json();
}

export async function createModelAlias(alias: ModelAlias): Promise<void> {
	const response = await fetch(`${ENDPOINT}/api/models/aliases`, {
		method: 'POST',
		headers: {
			'Content-Type': 'application/json'
		},
		body: JSON.stringify(alias)
	});
	if (!response.ok) {
		throw await response.text();
	}
}

export async function deleteModelAlias(alias: string): Promise<void> {
	const response = await fetch(`${ENDPOINT}/api/models/aliases/${alias}`, {
		method: 'DELETE'
	});
	if (!response.ok) {
		throw await response.text();
	}
}
