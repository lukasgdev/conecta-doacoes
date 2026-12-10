# Histórico de modificações

## Allysson Ferreira

- Implementou o cadastro e o login de doadores em Java. O formulário inicial pedia nome completo, e-mail, senha, telefone e endereço. Após a criação da conta, o doador entrava com e-mail e senha para acessar sua área. [Commit `d23db78`](https://github.com/lukasgdev/conecta-doacoes/commit/d23db783c880ed29033612f23297e03f51bb60e1)
- Separou a proteção da senha das regras de cadastro e login com o padrão Strategy. A implementação usa PBKDF2 com HMAC-SHA256, disponível no Java 17, e 600 mil iterações. O banco guarda o sal aleatório e o hash de cada senha. No login, o sistema repete o cálculo com a senha digitada e compara o resultado com o hash salvo. O sal diferencia os hashes de contas com a mesma senha, e as iterações aumentam o custo de cada tentativa. [Commit `d23db78`](https://github.com/lukasgdev/conecta-doacoes/commit/d23db783c880ed29033612f23297e03f51bb60e1)
- Implementou o padrão Adapter na classe `AdaptadorSqlite`, que permite ao Java executar operações por meio do programa `sqlite3`. O padrão DAO (Data Access Object) concentra as consultas e gravações. O arquivo `banco-inicial.sqlite` fornece a estrutura inicial, e `conecta-doacoes.sqlite` guarda as contas e o estoque no ambiente local. [Commit `d23db78`](https://github.com/lukasgdev/conecta-doacoes/commit/d23db783c880ed29033612f23297e03f51bb60e1)
- Unificou o cadastro e o login de doadores e beneficiários. Os dois perfis usam o mesmo formulário, as mesmas regras de validação, os campos de endereço do beneficiário e a tabela `contas`. O tipo de conta diferencia os perfis, e o e-mail é único dentro de cada tipo. [Commit `f3133c9`](https://github.com/lukasgdev/conecta-doacoes/commit/f3133c99c3b2cecb7e954f322e278f21c52d3fa6)
- Disponibilizou o cadastro, o login e a área do beneficiário na interface web. O estoque ficou restrito ao perfil de doador. [Commit `f3133c9`](https://github.com/lukasgdev/conecta-doacoes/commit/f3133c99c3b2cecb7e954f322e278f21c52d3fa6)
- Reutilizou o padrão Adapter por meio de `AdaptadorSqlite` e recriou o banco local vazio com a tabela compartilhada. Validou o cadastro, o login e as permissões de estoque em ambiente temporário. [Commit `f3133c9`](https://github.com/lukasgdev/conecta-doacoes/commit/f3133c99c3b2cecb7e954f322e278f21c52d3fa6)

- A interface web passou a usar React e Vite, com componentes do shadcn/ui e do Radix UI e transições do Framer Motion. A camada web em Java passou a servir a interface e a conectá-la às operações existentes de conta, estoque e pedidos. [Commit `44db45b`](https://github.com/lukasgdev/conecta-doacoes/commit/44db45b83c53b6b491f5f80058138baa1473638c)
- A paleta em verde e laranja segue a logomarca em aquarela. A marca foi ajustada para caber na barra lateral. O cabeçalho do Catálogo usa a logomarca, o do Carrinho mostra os elefantes com corações, o do Estoque traz o elefante com a lanterna e o de Solicitações reúne as três ilustrações.
- Entrar e Criar conta passaram a compartilhar a mesma tela. A logomarca e o texto motivacional ficam ao lado do formulário. O cartão mantém a largura ao alternar entre os dois estados, e a tela de acesso ficou sem cabeçalho superior.
- O cadastro ganhou máscaras de telefone e CEP. Os seletores de UF e município ficam na mesma linha e têm barra de rolagem. A lista de municípios acompanha a UF selecionada.
- O Catálogo passou a exibir os materiais em cartões com foto e saldo total disponível na plataforma, sem identificar os doadores. Os materiais entram no Carrinho pelo Catálogo, e o acesso ao Carrinho fica no menu.
- O Carrinho substituiu a tela de Solicitar materiais. Cada cartão apresenta a foto, a descrição e a quantidade do material. O beneficiário pode ajustar as quantidades, remover itens e confirmar o pedido.
- Estoque e Solicitações ficaram em telas separadas. A tabela de Estoque contém descrição, quantidade, data e hora da última atualização. Os filtros de descrição, quantidade e hora permitem pesquisar, marcar várias opções e selecionar todos os valores. As opções marcadas permanecem selecionadas ao mudar a busca.
- O filtro de data do Estoque permite escolher o início e o fim do período no calendário. Após escolher o início, o verde-claro acompanha o mouse ou as setas do teclado. Ao confirmar a data final, os dias do intervalo são destacados em sequência.
- A tabela de Solicitações reúne número do pedido, nome do solicitante, link **Ver materiais**, data, hora e ação. O link abre os itens e suas quantidades. Na versão inicial em React, o botão **Assumir** já aparecia com o ícone de uma mão segurando um livro e ficava desativado. A interface exibia um traço quando o servidor não fornecia data ou hora.

- O backend passou a registrar no SQLite a última alteração do saldo de cada material e a criação de cada solicitação. A API envia esses horários em UTC, e as telas de Estoque e Solicitações exibem as datas e horas no horário de Fortaleza. O banco local de testes foi recriado com a estrutura atualizada, sem migração.
- Quando um aceite reduz o saldo de um material que permanece no Estoque, o sistema atualiza a data e a hora desse saldo. A solicitação conserva sua data e hora de criação.
- A validação no navegador incluiu a exibição de data e hora nas duas telas, o aceite parcial e os filtros de descrição, quantidade, data e hora do Estoque. Os filtros também foram testados em conjunto e após a limpeza das seleções.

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
