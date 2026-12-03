from __future__ import annotations

from dataclasses import fields as dataclass_fields, is_dataclass
from datetime import datetime
from typing import Any, Callable


class AliasChoices:
    def __init__(self, *choices: str) -> None:
        self.choices = choices


class ConfigDict(dict[str, Any]):
    def __init__(self, *args: Any, **kwargs: Any) -> None:
        super().__init__(*args, **kwargs)


class FieldInfo:
    def __init__(
        self,
        default: Any = None,
        *,
        default_factory: Callable[[], Any] | None = None,
        validation_alias: AliasChoices | str | None = None,
        **kwargs: Any,
    ) -> None:
        del kwargs
        self.default = default
        self.default_factory = default_factory
        self.validation_alias = validation_alias


def Field(
    default: Any = None,
    *,
    default_factory: Callable[[], Any] | None = None,
    validation_alias: AliasChoices | str | None = None,
    **kwargs: Any,
) -> FieldInfo:
    return FieldInfo(
        default,
        default_factory=default_factory,
        validation_alias=validation_alias,
        **kwargs,
    )


class BaseModel:
    model_config: dict[str, Any] = {}

    def __init__(self, **kwargs: Any) -> None:
        annotations: dict[str, Any] = {}
        for cls in reversed(type(self).__mro__):
            annotations.update(getattr(cls, "__annotations__", {}))

        for name, annotation in annotations.items():
            if name in {"model_config"}:
                continue
            field_value = kwargs.get(name)
            if field_value is None:
                field_value = getattr(type(self), name, None)
                if isinstance(field_value, FieldInfo):
                    aliases = ()
                    alias = field_value.validation_alias
                    if isinstance(alias, AliasChoices):
                        aliases = alias.choices
                    elif isinstance(alias, str):
                        aliases = (alias,)
                    for candidate in aliases:
                        if candidate in kwargs:
                            field_value = kwargs[candidate]
                            break
                    else:
                        field_value = (
                            field_value.default_factory()
                            if field_value.default_factory is not None
                            else field_value.default
                        )
                elif name not in kwargs:
                    field_value = None
            setattr(self, name, field_value)

        for name, value in kwargs.items():
            if not hasattr(self, name):
                setattr(self, name, value)

    def model_dump(self, mode: str = "python") -> dict[str, Any]:
        del mode
        return {
            name: _json_value(value)
            for name, value in vars(self).items()
            if not name.startswith("_")
        }

    def model_dump_json(self) -> str:
        import json

        return json.dumps(self.model_dump(mode="json"))


def _json_value(value: Any) -> Any:
    if isinstance(value, BaseModel):
        return value.model_dump(mode="json")
    if isinstance(value, (datetime,)):
        return value.isoformat()
    if isinstance(value, (list, tuple)):
        return [_json_value(item) for item in value]
    if isinstance(value, dict):
        return {str(key): _json_value(item) for key, item in value.items()}
    return value
