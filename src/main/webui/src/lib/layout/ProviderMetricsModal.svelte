<script lang="ts">
	import * as API from '$lib/api';
	import type { InferenceProvider, ProviderMetrics, ProviderMetricsByKey } from '$lib/api';
	import Modal from './Modal.svelte';
	import { onMount } from 'svelte';

	interface Props {
		provider: InferenceProvider;
		keyDescriptions: Record<string, string>;
		onClose: () => void;
	}

	let { provider, keyDescriptions, onClose }: Props = $props();

	let breakdown: ProviderMetricsByKey | undefined = $state();
	let error: string = $state('');
	let resetting = $state(false);

	async function load() {
		try {
			const all = await API.getProviderMetrics();
			breakdown = all[provider.id];
			error = '';
		} catch (e) {
			error = String(e);
		}
	}

	onMount(load);

	async function reset() {
		if (resetting) {
			return;
		}
		resetting = true;
		try {
			await API.resetProviderMetrics();
			await load();
		} finally {
			resetting = false;
		}
	}

	function keyLabel(keyId: string): string {
		if (keyId === '_total') {
			return 'All keys';
		}
		const description = keyDescriptions[keyId];
		if (description && description.length > 0) {
			return `${description} (${keyId.slice(0, 8)}&hellip;)`;
		}
		return keyId;
	}

	function fmtMs(n: number): string {
		return n < 1000 ? n + ' ms' : (n / 1000).toFixed(1) + ' s';
	}

	function avg(sum: number, count: number): string {
		return count > 0 ? fmtMs(Math.round(sum / count)) : '—';
	}

	function rows(m: ProviderMetrics): [string, string][] {
		return [
			['Requests', `${m.requests} (${m.stream_requests} streamed, ${m.requests_failed} failed)`],
			['Prompt tokens', String(m.prompt_tokens)],
			['Completion tokens', String(m.completion_tokens)],
			['Total tokens', String(m.total_tokens)],
			['Cached prompt tokens', String(m.cached_tokens)],
			['Audio tokens (prompt)', String(m.audio_prompt_tokens)],
			['Audio tokens (completion)', String(m.audio_completion_tokens)],
			['Reasoning tokens', String(m.reasoning_tokens)],
			['Accepted prediction tokens', String(m.accepted_prediction_tokens)],
			['Rejected prediction tokens', String(m.rejected_prediction_tokens)],
			['Avg request time', avg(m.request_time_ms, m.requests)],
			['Avg queue wait', avg(m.queue_wait_ms, m.requests)],
			['Avg time to first token', avg(m.ttft_ms, m.ttft_samples)],
			['Avg time to first byte', avg(m.ttfb_ms, m.ttfb_samples)],
			['Data sent', API.formatBytes(m.bytes_sent)],
			['Data received', API.formatBytes(m.bytes_recv)],
			['Last used', new Date(m.last_used).toLocaleString()]
		];
	}
</script>

{#snippet statList(m: ProviderMetrics)}
	<dl class="space-y-0.5">
		{#each rows(m) as [label, value]}
			<div class="flex items-baseline justify-between gap-2 text-sm">
				<dt class="text-sand-11">{label}</dt>
				<dd class="font-mono text-sand-12">{value}</dd>
			</div>
		{/each}
	</dl>
{/snippet}

<Modal title="Metrics - {provider.id}" {onClose}>
	<div class="max-h-[70vh] space-y-4 overflow-y-auto pr-1">
		{#if error.length > 0}
			<p class="text-sm text-[#e52a2a]">{error}</p>
		{:else if !breakdown}
			<p class="text-sm text-sand-11">No recorded requests.</p>
		{:else}
			{@const keyId = '_total'}
			{@const byModel = breakdown._total}
			<!-- {#each Object.entries(breakdown) as [keyId, byModel]} -->
			<div class="space-y-1">
				<h4 class="font-mono text-xs text-sand-11">{keyLabel(keyId)}</h4>

				{@render statList(byModel._total)}

				{#each Object.entries(byModel).filter(([model]) => model !== '_total') as [model, m]}
					<h5 class="pt-1 font-mono text-[11px] text-sand-11">- {model}</h5>
					<div class="ml-3">
						{@render statList(m)}
					</div>
				{/each}
			</div>
			<!-- {/each} -->
		{/if}
	</div>

	<button
		onclick={reset}
		disabled={resetting}
		class="rounded-lg bg-sand-3 p-2 text-xs text-sand-12 focus:ring-2 focus:ring-amber-7 focus:outline-none"
		class:hover:bg-sand-4={!resetting}
		class:text-sand-11={resetting}
	>
		{resetting ? 'Resetting...' : 'Reset all metrics'}
	</button>
</Modal>
