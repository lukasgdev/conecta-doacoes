# Histórico de modificações

## Allysson Ferreira

- Implementou o cadastro e o login de doadores em Java. O formulário inicial pedia nome completo, e-mail, senha, telefone e endereço. Após a criação da conta, o doador entrava com e-mail e senha para acessar sua área. [Commit `d23db78`](https://github.com/lukasgdev/conecta-doacoes/commit/d23db783c880ed29033612f23297e03f51bb60e1)
- Separou a proteção da senha das regras de cadastro e login com o padrão Strategy. A implementação usa PBKDF2 com HMAC-SHA256, disponível no Java 17, e 600 mil iterações. O banco guarda o sal aleatório e o hash de cada senha. No login, o sistema repete o cálculo com a senha digitada e compara o resultado com o hash salvo. O sal diferencia os hashes de contas com a mesma senha, e as iterações aumentam o custo de cada tentativa. [Commit `d23db78`](https://github.com/lukasgdev/conecta-doacoes/commit/d23db783c880ed29033612f23297e03f51bb60e1)
- Implementou o padrão Adapter na classe `AdaptadorSqlite`, que permite ao Java executar operações por meio do programa `sqlite3`. O padrão DAO (Data Access Object) concentra as consultas e gravações. O arquivo `banco-inicial.sqlite` fornece a estrutura inicial, e `conecta-doacoes.sqlite` guarda as contas e o estoque no ambiente local. [Commit `d23db78`](https://github.com/lukasgdev/conecta-doacoes/commit/d23db783c880ed29033612f23297e03f51bb60e1)
- Unificou o cadastro e o login de doadores e beneficiários. Os dois perfis usam o mesmo formulário, as mesmas regras de validação, os campos de endereço do beneficiário e a tabela `contas`. O tipo de conta diferencia os perfis, e o e-mail é único dentro de cada tipo. [Commit `f3133c9`](https://github.com/lukasgdev/conecta-doacoes/commit/f3133c99c3b2cecb7e954f322e278f21c52d3fa6)
- Disponibilizou o cadastro, o login e a área do beneficiário na interface web. O estoque ficou restrito ao perfil de doador. [Commit `f3133c9`](https://github.com/lukasgdev/conecta-doacoes/commit/f3133c99c3b2cecb7e954f322e278f21c52d3fa6)
- Reutilizou o padrão Adapter por meio de `AdaptadorSqlite` e recriou o banco local vazio com a tabela compartilhada. Validou o cadastro, o login e as permissões de estoque em ambiente temporário. [Commit `f3133c9`](https://github.com/lukasgdev/conecta-doacoes/commit/f3133c99c3b2cecb7e954f322e278f21c52d3fa6)

## Abel Lucas Cavalcante de Melo

- Desenvolveu o HTML e o CSS das telas de cadastro e login em paralelo à implementação em Java. Os formulários enviavam os dados ao servidor para validar o cadastro ou conferir as credenciais. O CSS definia o layout e a aparência dos campos e botões. [Commit `868f4e8`](https://github.com/lukasgdev/conecta-doacoes/commit/868f4e8d1f17d0433c103e62cef4b08780e6a3fe)
- Criou a entidade, o objeto de cadastro e o DAO SQLite de beneficiários, com endereço dividido em logradouro, número, complemento, bairro, CEP, município e UF. [Commit `b24189f`](https://github.com/lukasgdev/conecta-doacoes/commit/b24189ff846e859d8d994b0d74c7b9b6dd4d9fcb)
- Implementou as regras de validação do cadastro e a autenticação de beneficiários na classe `ContaBeneficiarioBO`. [Commit `e5e85dc`](https://github.com/lukasgdev/conecta-doacoes/commit/e5e85dc47947fefd98fb68a0f517ab84badfeb49)

A equipe planejou revezar a criação das telas nas etapas seguintes e ampliar a participação de Abel no código Java.

## Lukas Gomes da Silva

- Desenvolveu a tela e o código Java do estoque do doador, conforme o registro da equipe. Na tela, o doador escolhe o material e informa a quantidade. O servidor valida os dados e atualiza o estoque daquele doador no SQLite. A mudança entrou no commit registrado em nome de Allysson Ferreira. [Commit `d23db78`](https://github.com/lukasgdev/conecta-doacoes/commit/d23db783c880ed29033612f23297e03f51bb60e1)
- A página inicial passou a redirecionar para `/entrar`. O login usa e-mail e senha e encaminha o usuário para o perfil escolhido no cadastro. Novas contas exigem e-mail único entre os dois perfis.
- O cadastro ganhou exemplos de preenchimento, asteriscos nos campos obrigatórios e seletores de UF e município. A lista local do IBGE limita os municípios à UF selecionada, e o servidor valida essa combinação.
- A área do beneficiário passou a mostrar material, quantidade disponível e nome do doador. Cada beneficiário monta seu pedido em um rascunho próprio da sessão.
- A confirmação passou a gravar o pedido e seus itens no SQLite. A área do doador passou a listar os pedidos confirmados com número, material, quantidade e nome do beneficiário.
- O fluxo foi verificado com duas contas em um banco temporário, incluindo o reenvio da confirmação e a consulta aos dados após reiniciar o servidor.