<?php

declare(strict_types=1);

namespace Example\LwsDriver;

require_once __DIR__ . '/src/AdapterError.php';
require_once __DIR__ . '/src/ClientInfo.php';
require_once __DIR__ . '/src/LwsDriverAdapter.php';
require_once __DIR__ . '/src/AbstractAdapter.php';
require_once __DIR__ . '/src/AdapterRunner.php';

/** A client that fails in every way the runner has to outlive (driver/kit-tests/README.md). */
final class StubAdapter extends AbstractAdapter
{
    public function client(): ClientInfo
    {
        return new ClientInfo('A failing client (PHP)', '0.0.0');
    }

    public function auth(): array
    {
        return ['none'];
    }

    public function configure(\stdClass $args): array|\stdClass
    {
        return [];
    }

    public function read(\stdClass $args): array|\stdClass
    {
        echo "stray echo\n";
        printf("stray %s\n", 'printf');
        trigger_error('stray warning', E_USER_WARNING);
        return [
            'metadata' => ['url' => $args->url, 'status' => 200],
            'notModified' => false,
            'body' => ['text' => $args->accept],
            'strays' => ['stray echo', 'stray printf', 'stray warning'],
        ];
    }

    public function search(\stdClass $args): array|\stdClass
    {
        return [1, 2]; // a list, not an object
    }

    public function head(\stdClass $args): array|\stdClass
    {
        return 'not an array'; // a TypeError, which is no Exception
    }

    public function create(\stdClass $args): array|\stdClass
    {
        throw new AdapterError('NotFoundException', 404, "the client's own name for it");
    }

    public function update(\stdClass $args): array|\stdClass
    {
        throw AdapterError::http(0, 'no response');
    }

    public function patch(\stdClass $args): array|\stdClass
    {
        return ['size' => NAN];
    }

    public function listContainer(\stdClass $args): array|\stdClass
    {
        throw new \InvalidArgumentException("the client's own check of an argument");
    }

    public function grantAccess(\stdClass $args): array|\stdClass
    {
        throw AdapterError::http(403, 'Forbidden', ['type' => 'about:blank', 'title' => 'Forbidden', 'detail' => null]);
    }

    public function getAccessGrant(\stdClass $args): array|\stdClass
    {
        return ['document' => ['id' => $args->url, 'expires' => null, 'access' => [['action' => null]]]];
    }

    public function delete(\stdClass $args): array|\stdClass
    {
        return [];
    }
}

AdapterRunner::serve(new StubAdapter());
exit(0);
