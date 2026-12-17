from __future__ import annotations

import importlib.util
import os
import shutil
import subprocess
from pathlib import Path

from app.model_adaptation.models import (
    AdaptationStrategyType,
    CostBreakdownEstimate,
    HardwareFeasibilityClass,
    HardwareProbeReport,
    OpenModelSpec,
)


class HardwareAndCostEngine:
    """
    Probes actual host CPU, RAM, disk storage, GPU/VRAM (via nvidia-smi if present),
    and installed ML compute frameworks (`torch`, `transformers`, `peft`, `bitsandbytes`, `trl`, `accelerate`).
    Strictly separates measured host facts from estimated compute/cost requirements.
    Never assumes an Android phone can train foundation models and never initiates cloud billing.
    """

    def probe_host_environment(self) -> dict[str, object]:
        cpu_cores = int(os.cpu_count() or 1)
        ram_total_gb = 0.0
        ram_avail_gb = 0.0
        meminfo = Path("/proc/meminfo")
        if meminfo.exists():
            try:
                for line in meminfo.read_text(encoding="utf-8", errors="ignore").splitlines():
                    if line.startswith("MemTotal:"):
                        kb = float(line.split()[1])
                        ram_total_gb = kb / (1024.0 * 1024.0)
                    elif line.startswith("MemAvailable:"):
                        kb = float(line.split()[1])
                        ram_avail_gb = kb / (1024.0 * 1024.0)
            except (OSError, ValueError, IndexError):
                pass

        disk_usage = shutil.disk_usage(".")
        disk_free_gb = disk_usage.free / (1024.0 ** 3)

        frameworks = {
            pkg: (importlib.util.find_spec(pkg) is not None)
            for pkg in ("torch", "transformers", "peft", "bitsandbytes", "trl", "accelerate")
        }

        gpu_present = False
        gpu_name: str | None = None
        vram_gb = 0.0
        if shutil.which("nvidia-smi"):
            try:
                out = subprocess.check_output(
                    ["nvidia-smi", "--query-gpu=name,memory.total", "--format=csv,noheader,nounits"],
                    stderr=subprocess.DEVNULL,
                    timeout=2.0,
                    text=True,
                ).strip()
                if out:
                    first = out.splitlines()[0].split(",")
                    gpu_present = True
                    gpu_name = first[0].strip()
                    if len(first) > 1:
                        vram_gb = float(first[1].strip()) / 1024.0
            except Exception:
                pass

        return {
            "cpu_cores": cpu_cores,
            "ram_total_gb": round(ram_total_gb, 2),
            "ram_available_gb": round(ram_avail_gb, 2),
            "disk_free_gb": round(disk_free_gb, 2),
            "gpu_present": gpu_present,
            "gpu_name": gpu_name,
            "vram_gb": round(vram_gb, 2),
            "frameworks": frameworks,
        }

    def assess_feasibility(
        self,
        *,
        model: OpenModelSpec,
        strategy: AdaptationStrategyType,
        example_count: int,
        target_environment: str = "host_container",
        override_probe: dict[str, object] | None = None,
    ) -> HardwareProbeReport:
        probe = override_probe or self.probe_host_environment()
        cpu_cores = int(probe.get("cpu_cores", 1))  # type: ignore[arg-type]
        ram_total = float(probe.get("ram_total_gb", 0.0))  # type: ignore[arg-type]
        ram_avail = float(probe.get("ram_available_gb", 0.0))  # type: ignore[arg-type]
        disk_free = float(probe.get("disk_free_gb", 0.0))  # type: ignore[arg-type]
        gpu_present = bool(probe.get("gpu_present", False))
        gpu_name = probe.get("gpu_name")
        vram_gb = float(probe.get("vram_gb", 0.0))  # type: ignore[arg-type]
        frameworks = dict(probe.get("frameworks") or {})  # type: ignore[arg-type]

        if strategy == AdaptationStrategyType.RAG_INSTEAD_OF_FINE_TUNING:
            req_vram = 0.0
            req_ram = 2.0
            req_disk = 0.2
            est_mins = 1.0
        elif strategy == AdaptationStrategyType.FULL_FINE_TUNING:
            req_vram = model.min_vram_full_ft_gb
            req_ram = max(32.0, model.min_vram_full_ft_gb * 0.8)
            req_disk = model.disk_size_gb * 3.0
            est_mins = max(25.0, example_count * 0.45)
        elif strategy == AdaptationStrategyType.LORA:
            req_vram = model.min_vram_lora_gb
            req_ram = max(16.0, model.disk_size_gb * 2.0)
            req_disk = model.disk_size_gb * 1.8
            est_mins = max(12.0, example_count * 0.2)
        else:  # QLORA / SFT / DISTILLATION / PREFERENCE_OPTIMIZATION
            req_vram = model.min_vram_qlora_gb
            req_ram = max(12.0, model.disk_size_gb * 1.6)
            req_disk = model.disk_size_gb * 1.5
            est_mins = max(15.0, example_count * 0.25)

        if target_environment == "android_device":
            return HardwareProbeReport(
                target_environment="android_device",
                measured_cpu_cores=cpu_cores,
                measured_ram_total_gb=ram_total,
                measured_ram_available_gb=ram_avail,
                measured_disk_free_gb=disk_free,
                measured_gpu_present=False,
                measured_gpu_name=None,
                measured_vram_gb=0.0,
                measured_frameworks={k: False for k in ("torch", "transformers", "peft", "bitsandbytes", "trl", "accelerate")},
                estimated_required_vram_gb=req_vram,
                estimated_required_ram_gb=req_ram,
                estimated_required_disk_gb=req_disk,
                estimated_duration_minutes=est_mins,
                feasibility_class=HardwareFeasibilityClass.INSUFFICIENT_RESOURCES,
                mobile_phone_training_feasible=False,
                recommendation_note=(
                    f"Android handsets cannot execute {model.display_name} ({strategy.value}) weight training locally; "
                    f"prepare datasets on backend and dispatch only to approved external GPU nodes."
                ),
            )

        has_training_stack = bool(
            frameworks.get("torch") and frameworks.get("transformers") and frameworks.get("peft")
        )
        if strategy == AdaptationStrategyType.RAG_INSTEAD_OF_FINE_TUNING:
            feasibility = HardwareFeasibilityClass.LOCAL_EXECUTION_AVAILABLE
            note = "Retrieval-only update runs on current CPU/storage with zero GPU training required."
        elif (
            gpu_present
            and vram_gb >= req_vram
            and disk_free >= req_disk
            and ram_avail >= min(req_ram, 8.0)
            and has_training_stack
        ):
            feasibility = HardwareFeasibilityClass.LOCAL_EXECUTION_AVAILABLE
            note = f"Host GPU ({gpu_name}, {vram_gb:.1f} GB VRAM) and Python PEFT stack satisfy estimated requirements."
        elif disk_free < max(4.0, req_disk * 0.25) and not gpu_present:
            feasibility = HardwareFeasibilityClass.INSUFFICIENT_RESOURCES
            note = "Host lacks GPU VRAM, PEFT stack, and sufficient local disk headroom for base weight checkpoints."
        else:
            feasibility = HardwareFeasibilityClass.EXTERNAL_COMPUTE_REQUIRED
            missing = [k for k in ("torch", "transformers", "peft") if not frameworks.get(k)]
            stack_note = f" missing libs={','.join(missing)}" if missing else ""
            note = (
                f"No suitable local training GPU (detected VRAM={vram_gb:.1f} GB, needed {req_vram:.1f} GB;{stack_note}). "
                "Local CPU dry-run & dataset validation supported; actual weight training requires external GPU worker."
            )

        return HardwareProbeReport(
            target_environment=target_environment,
            measured_cpu_cores=cpu_cores,
            measured_ram_total_gb=ram_total,
            measured_ram_available_gb=ram_avail,
            measured_disk_free_gb=disk_free,
            measured_gpu_present=gpu_present,
            measured_gpu_name=str(gpu_name) if gpu_name else None,
            measured_vram_gb=vram_gb,
            measured_frameworks={str(k): bool(v) for k, v in frameworks.items()},
            estimated_required_vram_gb=req_vram,
            estimated_required_ram_gb=req_ram,
            estimated_required_disk_gb=req_disk,
            estimated_duration_minutes=est_mins,
            feasibility_class=feasibility,
            mobile_phone_training_feasible=False,
            recommendation_note=note,
        )

    def estimate_costs(
        self,
        *,
        model: OpenModelSpec,
        strategy: AdaptationStrategyType,
        hardware: HardwareProbeReport,
        example_count: int,
        epochs: int = 2,
    ) -> CostBreakdownEstimate:
        if strategy == AdaptationStrategyType.RAG_INSTEAD_OF_FINE_TUNING:
            return CostBreakdownEstimate(
                is_estimate=True,
                currency="USD",
                dataset_preparation_usd=0.0,
                training_compute_usd=0.0,
                evaluation_compute_usd=0.0,
                storage_usd=0.01,
                inference_hosting_monthly_usd=0.0,
                recurring_ops_monthly_usd=0.0,
                total_one_time_usd=0.01,
                assumptions=(
                    "Retrieval uses existing Phase 32 Knowledge Engine without GPU weight training.",
                ),
            )

        # Conservative market assumptions per GPU hour (~$1.10/hr L4/A10G, ~$2.50/hr A100-80G)
        gpu_hourly_rate = 2.60 if strategy == AdaptationStrategyType.FULL_FINE_TUNING or model.min_vram_lora_gb >= 24.0 else 1.15
        prep_cost = round(max(0.05, example_count * 0.002), 4)
        hours = max(0.2, (hardware.estimated_duration_minutes * max(1, epochs)) / 60.0)
        training_cost = round(
            0.0 if hardware.feasibility_class == HardwareFeasibilityClass.LOCAL_EXECUTION_AVAILABLE else hours * gpu_hourly_rate,
            4,
        )
        eval_cost = round(0.18 + (example_count * 0.001), 4)
        storage_cost = round(max(0.05, hardware.estimated_required_disk_gb * 0.025), 4)
        inference_monthly = round(18.0 + (model.parameter_count_billions * 7.5), 2)
        ops_monthly = round(inference_monthly * 0.15, 2)
        one_time = round(prep_cost + training_cost + eval_cost + storage_cost, 4)

        return CostBreakdownEstimate(
            is_estimate=True,
            currency="USD",
            dataset_preparation_usd=prep_cost,
            training_compute_usd=training_cost,
            evaluation_compute_usd=eval_cost,
            storage_usd=storage_cost,
            inference_hosting_monthly_usd=inference_monthly,
            recurring_ops_monthly_usd=ops_monthly,
            total_one_time_usd=one_time,
            assumptions=(
                f"Estimated at ${gpu_hourly_rate:.2f}/hr external cloud GPU for {hours:.2f} hrs ({epochs} epochs).",
                f"Storage estimated for {hardware.estimated_required_disk_gb:.1f} GB checkpoints + artifacts.",
                "No automatic cloud GPU provisioning or credit spend is performed by this estimator.",
            ),
        )
