//! miracle-core: what MiracleToolChain's native tool (and the installer beside it) share with
//! the Java tool, behaviour for behaviour: the loader's TOML subset and mod cards, Mojang's
//! downloads and caches, Java discovery and Temurin provisioning, other loaders' mod cards.

pub mod jstr;
pub mod json;
pub mod toml;
pub mod modcard;
pub mod env;
pub mod error;
pub mod http;
pub mod mojang;
pub mod targets;
pub mod java;
pub mod cards;
