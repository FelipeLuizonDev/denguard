"""Configuração do worker (SCN-RF09-18)."""

import pytest

from denguard_agent.config import ConfigError, Settings

KEY = "chave-ficticia-do-worker-com-mais-de-32-caracteres"


def env(**overrides: str) -> dict[str, str]:
    values = {"WORKER_KEY": KEY}
    values.update(overrides)
    return values


def test_scn_rf09_18_defaults():
    settings = Settings.from_env(env())

    assert settings.api_url == "http://localhost:8080"
    assert settings.worker_key.get_secret_value() == KEY
    assert settings.ollama_url == "http://localhost:11434"
    assert settings.ollama_model == "qwen3:4b-instruct"
    assert settings.max_rounds == 5
    assert settings.time_budget == 240
    assert settings.temperature == 0.2
    assert settings.think is False
    assert settings.poll_interval == 5
    assert settings.log_format == "text"


def test_scn_rf09_18_readsEveryVariable():
    settings = Settings.from_env(env(
        DENGUARD_API_URL="https://api.denguard.example/",
        OLLAMA_URL="http://127.0.0.1:11434",
        OLLAMA_MODEL="qwen3:8b",
        ANALYSIS_MAX_ROUNDS="10",
        ANALYSIS_TIME_BUDGET="600",
        ANALYSIS_TEMPERATURE="0",
        OLLAMA_THINK="true",
        POLL_INTERVAL="1.5",
        LOG_FORMAT="json",
    ))

    assert settings.api_url == "https://api.denguard.example"
    assert settings.ollama_url == "http://127.0.0.1:11434"
    assert settings.ollama_model == "qwen3:8b"
    assert settings.max_rounds == 10
    assert settings.time_budget == 600
    assert settings.temperature == 0
    assert settings.think is True
    assert settings.poll_interval == 1.5
    assert settings.log_format == "json"


@pytest.mark.parametrize("key", [None, "", "curta-demais"])
def test_scn_rf09_18_workerKeyIsRequiredWithAtLeast32Characters(key):
    values = env()
    if key is None:
        del values["WORKER_KEY"]
    else:
        values["WORKER_KEY"] = key

    with pytest.raises(ConfigError) as error:
        Settings.from_env(values)

    assert "WORKER_KEY" in str(error.value)


@pytest.mark.parametrize("variable", ["DENGUARD_API_URL", "OLLAMA_URL"])
def test_scn_rf09_18_plainHttpOnlyForLocalHost(variable):
    with pytest.raises(ConfigError) as error:
        Settings.from_env(env(**{variable: "http://denguard.example:8080"}))
    assert variable in str(error.value)

    with pytest.raises(ConfigError):
        Settings.from_env(env(**{variable: "ftp://localhost"}))

    assert Settings.from_env(env(**{variable: "https://denguard.example"}))
    assert Settings.from_env(env(**{variable: "http://localhost:9000"}))


@pytest.mark.parametrize(
    ("variable", "value"),
    [
        ("ANALYSIS_MAX_ROUNDS", "1"),
        ("ANALYSIS_MAX_ROUNDS", "11"),
        ("ANALYSIS_MAX_ROUNDS", "cinco"),
        ("ANALYSIS_TIME_BUDGET", "0"),
        ("ANALYSIS_TEMPERATURE", "1.5"),
        ("OLLAMA_THINK", "talvez"),
        ("POLL_INTERVAL", "-1"),
        ("LOG_FORMAT", "xml"),
        ("OLLAMA_MODEL", ""),
    ],
)
def test_scn_rf09_18_invalidValuesStopTheStart(variable, value):
    with pytest.raises(ConfigError) as error:
        Settings.from_env(env(**{variable: value}))

    assert variable in str(error.value)


def test_scn_rf09_18_reportsAllErrorsTogether():
    with pytest.raises(ConfigError) as error:
        Settings.from_env({"ANALYSIS_MAX_ROUNDS": "1", "LOG_FORMAT": "xml"})

    message = str(error.value)
    assert "WORKER_KEY" in message
    assert "ANALYSIS_MAX_ROUNDS" in message
    assert "LOG_FORMAT" in message


def test_scn_rf09_18_reprNeverShowsTheKey():
    settings = Settings.from_env(env())

    assert KEY not in repr(settings)
    assert KEY not in str(settings)
